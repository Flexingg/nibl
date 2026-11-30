package com.bytelog.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream

/**
 * How much detail photos keep when they're sent to an AI (Settings → AI photo quality). The long edge is capped at
 * [maxDim] px and the JPEG saved at [quality]. Higher keeps small print (nutrition labels, receipts) legible at the
 * cost of a bigger upload.
 */
enum class PhotoUploadQuality(val label: String, val maxDim: Int, val quality: Int, val description: String) {
    STANDARD("Standard", 1600, 88, "1600 px · smaller, faster uploads"),
    HIGH("High", 2048, 92, "2048 px · sharper small text"),
    MAX("Max", 3072, 95, "3072 px · near original, large uploads");

    companion object {
        val DEFAULT = HIGH
        fun fromName(name: String?): PhotoUploadQuality = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

object ImageUtils {

    /** The user's chosen AI photo quality; kept current from settings by the application. */
    @Volatile var uploadQuality: PhotoUploadQuality = PhotoUploadQuality.DEFAULT

    /**
     * Scale down a bitmap so its largest dimension is at most [maxDim], compress to JPEG at [quality], and return a
     * Base64 encoded string. [maxDim] and [quality] are floors: the user's [uploadQuality] can only raise them.
     */
    fun convertBitmapToBase64(bitmap: Bitmap, maxDim: Int = 0, quality: Int = 0): String {
        val maxDim = maxOf(maxDim, uploadQuality.maxDim)
        val quality = maxOf(quality, uploadQuality.quality).coerceAtMost(100)
        val outputStream = ByteArrayOutputStream()
        val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
            val scale = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else bitmap

        scaled.compress(Bitmap.CompressFormat.JPEG, quality, outputStream)
        return Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
    }

    /**
     * Decode a base64 string (with or without data URI prefix) into a Bitmap.
     */
    fun decodeBase64ToBitmap(base64: String): Bitmap? {
        return try {
            val clean = if (base64.contains(",")) base64.substringAfter(",") else base64
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Load a bitmap safely from a content URI.
     */
    fun loadBitmapFromUri(context: Context, uri: Uri): Bitmap? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Loads a photo from [uri] at most [maxDim] on its longest side (decoded small to begin with, so a 12 MP
     * camera photo doesn't fill memory), turned upright from its EXIF orientation. By default it keeps as much
     * detail as the user's [uploadQuality] will send.
     */
    fun loadScaledFromUri(context: Context, uri: Uri, maxDim: Int = uploadQuality.maxDim): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim) sample *= 2
        val bmp = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
        val degrees = runCatching {
            context.contentResolver.openInputStream(uri)?.use { s ->
                when (android.media.ExifInterface(s).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)
        if (bmp != null && degrees != 0f) {
            val m = android.graphics.Matrix().apply { postRotate(degrees) }
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        } else bmp
    } catch (_: Exception) {
        null
    }
}
