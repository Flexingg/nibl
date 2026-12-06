package com.bytelog.app.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import com.bytelog.app.util.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Food entry photos, kept on the phone under `localDir/{entryId}/` (their "paths" are absolute file paths).
 *
 * The entryId -> paths index is persisted in `context.filesDir/entry_photo_index.json` so Diary rows can show
 * thumbnails without a Room schema change.
 */
class EntryPhotos(private val localDir: File) {

    private val indexJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private val indexLock = Any()
    private val indexSerializer = MapSerializer(String.serializer(), ListSerializer(String.serializer()))

    @Volatile
    private var indexLoaded = false
    private val _photoIndex = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val photoIndex: StateFlow<Map<String, List<String>>> = _photoIndex.asStateFlow()

    /** Small in-memory bitmap cache keyed by "$relativePath@$maxDim" (~8 MB budget). */
    private val memoryCache = object : LruCache<String, Bitmap>(8 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    /** Saves [newFiles] and keeps [keepPaths] for a food entry (or meal entry when [isMealEntry] is true). */
    suspend fun uploadEntryPhotos(
        entryId: String,
        keepPaths: List<String>,
        newFiles: List<File>,
        isMealEntry: Boolean = false
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(localDir, entryId.replace(Regex("[^A-Za-z0-9_-]"), "_")).apply { mkdirs() }
            val kept = keepPaths.filter { File(it).exists() }
            dir.listFiles()?.filter { it.absolutePath !in kept }?.forEach { it.delete() }
            kept + newFiles.map { f ->
                val dest = File(dir, "${UUID.randomUUID()}.jpg")
                f.copyTo(dest, overwrite = true)
                dest.absolutePath
            }
        }
    }

    /** Deletes all photos attached to [entryId]. */
    suspend fun clearEntryPhotos(
        entryId: String,
        isMealEntry: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            File(localDir, entryId.replace(Regex("[^A-Za-z0-9_-]"), "_")).deleteRecursively()
            Unit
        }
    }

    /**
     * Loads the photo at [relativePath] (a file on the phone), downsampled to [maxDim] pixels on the longest edge.
     * Photos older versions downloaded from a server are still shown from the disk cache.
     */
    suspend fun fetchEntryPhotoBitmap(
        context: Context,
        relativePath: String,
        maxDim: Int = 1024
    ): Bitmap? = withContext(Dispatchers.IO) {
        val trimmed = relativePath.trim()
        if (trimmed.isEmpty()) return@withContext null

        val memKey = "$trimmed@$maxDim"
        memoryCache.get(memKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        val file = if (trimmed.startsWith("/")) File(trimmed)
        else File(File(context.cacheDir, CACHE_DIR_NAME), "${sha256Hex(trimmed)}.img")
        if (!file.exists() || file.length() == 0L) return@withContext null
        val decoded = decodeSampledFile(file, maxDim)
        if (decoded != null) {
            memoryCache.put(memKey, decoded)
        }
        decoded
    }

    /**
     * Loads a photo from [uri], rotates per EXIF, scales down to at most [maxDim] on the longest side,
     * and compresses to JPEG at [quality]% into a temporary cache file.
     */
    suspend fun compressUriToJpegFile(
        context: Context,
        uri: Uri,
        maxDim: Int = 1600,
        quality: Int = 85
    ): File? = withContext(Dispatchers.IO) {
        try {
            val loaded = ImageUtils.loadScaledFromUri(context, uri, maxDim = maxDim) ?: return@withContext null
            val scaled = if (loaded.width > maxDim || loaded.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / loaded.width, maxDim.toFloat() / loaded.height)
                Bitmap.createScaledBitmap(
                    loaded,
                    (loaded.width * ratio).toInt().coerceAtLeast(1),
                    (loaded.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                loaded
            }
            val dir = File(context.cacheDir, UPLOAD_DIR_NAME).apply { mkdirs() }
            val outFile = File(dir, "entry_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg")
            FileOutputStream(outFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
            if (scaled !== loaded) loaded.recycle()
            outFile
        } catch (_: Exception) {
            null
        }
    }

    // ---- Local entryId -> List<String> JSON index ----

    fun getCachedPhotos(context: Context, entryId: String): List<String> {
        ensureIndexLoaded(context)
        return _photoIndex.value[entryId].orEmpty()
    }

    fun getAllCachedPhotos(context: Context): Map<String, List<String>> {
        ensureIndexLoaded(context)
        return _photoIndex.value
    }

    fun setCachedPhotos(context: Context, entryId: String, paths: List<String>) {
        synchronized(indexLock) {
            ensureIndexLoadedLocked(context)
            val next = _photoIndex.value.toMutableMap()
            val cleaned = paths.map { it.trim() }.filter { it.isNotEmpty() }
            if (cleaned.isEmpty()) next.remove(entryId) else next[entryId] = cleaned
            _photoIndex.value = next
            writeIndexLocked(context, next)
        }
    }

    fun mergeCachedPhotos(context: Context, mapping: Map<String, List<String>>) {
        if (mapping.isEmpty()) return
        synchronized(indexLock) {
            ensureIndexLoadedLocked(context)
            val next = _photoIndex.value.toMutableMap()
            mapping.forEach { (id, paths) ->
                val cleaned = paths.map { it.trim() }.filter { it.isNotEmpty() }
                if (cleaned.isEmpty()) next.remove(id) else next[id] = cleaned
            }
            _photoIndex.value = next
            writeIndexLocked(context, next)
        }
    }

    fun clearCachedPhotos(context: Context, entryId: String) {
        setCachedPhotos(context, entryId, emptyList())
    }

    private fun ensureIndexLoaded(context: Context) {
        if (indexLoaded) return
        synchronized(indexLock) {
            ensureIndexLoadedLocked(context)
        }
    }

    private fun ensureIndexLoadedLocked(context: Context) {
        if (indexLoaded) return
        val file = File(context.filesDir, INDEX_FILE_NAME)
        val loaded = if (file.exists()) {
            runCatching {
                indexJson.decodeFromString(indexSerializer, file.readText())
            }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }
        _photoIndex.value = loaded
        indexLoaded = true
    }

    private fun writeIndexLocked(context: Context, data: Map<String, List<String>>) {
        runCatching {
            val file = File(context.filesDir, INDEX_FILE_NAME)
            val tmp = File(context.filesDir, "$INDEX_FILE_NAME.tmp")
            tmp.writeText(indexJson.encodeToString(indexSerializer, data))
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        }
    }

    // ---- Internal helpers ----

    private fun decodeSampledFile(file: File, maxDim: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim) {
                sample *= 2
            }
            BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val CACHE_DIR_NAME = "entry_photos"
        private const val UPLOAD_DIR_NAME = "entry_photos_upload"
        private const val INDEX_FILE_NAME = "entry_photo_index.json"
    }
}
