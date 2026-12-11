package com.bytelog.app.ui.foods

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.bytelog.app.util.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Photos of foods, kept on the phone in `files/food_photos/`. */
object FoodPhotos {
    private const val DIR = "food_photos"

    /** Scales the picked or taken photo down and keeps it; returns its path, or null if it couldn't be read. */
    suspend fun keep(context: Context, uri: Uri, maxDim: Int = 1024): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bmp = ImageUtils.loadScaledFromUri(context, uri, maxDim = maxDim) ?: return@runCatching null
            val dir = File(context.filesDir, DIR).apply { mkdirs() }
            val out = File(dir, "${UUID.randomUUID()}.jpg")
            out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            out.absolutePath
        }.getOrNull()
    }

    /** A file for the camera to write into (shared through the app's photo FileProvider). */
    fun cameraUri(context: Context): Uri {
        val dir = File(context.cacheDir, "meal_photos").apply { mkdirs() }
        return FileProvider.getUriForFile(context, "${context.packageName}.photos", File(dir, "food_${System.currentTimeMillis()}.jpg"))
    }

    /** The photo as a bitmap no bigger than [maxDim], or null. */
    suspend fun load(path: String?, maxDim: Int = 512): Bitmap? = withContext(Dispatchers.IO) {
        if (path.isNullOrBlank() || !File(path).exists()) return@withContext null
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxDim && bounds.outHeight / (sample * 2) >= maxDim) sample *= 2
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
    }
}

/** A small rounded thumbnail of the food's photo; nothing when it has none. */
@androidx.compose.runtime.Composable
fun FoodThumb(path: String?, size: androidx.compose.ui.unit.Dp = 44.dp, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier) {
    if (path.isNullOrBlank()) return
    val bmp by androidx.compose.runtime.produceState<Bitmap?>(null, path) { value = FoodPhotos.load(path, 160) }
    bmp?.let {
        androidx.compose.foundation.Image(
            it.asImageBitmap(), contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = modifier.size(size).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
        )
    }
}
