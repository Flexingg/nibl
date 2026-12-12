package com.bytelog.app.ui.logging

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage

/** What reading a barcode out of a saved picture found. */
sealed interface BarcodeImageResult {
    data class Found(val code: String) : BarcodeImageResult
    /** The picture opened but no barcode could be read in it. */
    data object NoBarcode : BarcodeImageResult
    /** The picture couldn't be opened. */
    data object Unreadable : BarcodeImageResult

    /** The message to show for a picture that gave no barcode, or null when one was found. */
    fun problem(): String? = when (this) {
        is Found -> null
        NoBarcode -> "No barcode found in that picture"
        Unreadable -> "Couldn't open that picture"
    }
}

/**
 * Opens the gallery and reads the first barcode in the picture chosen: for a screenshot of a product page, or a photo
 * taken earlier. Returns the function that opens the gallery; nothing is reported if the user backs out of it.
 */
@Composable
fun rememberBarcodeImagePicker(onResult: (BarcodeImageResult) -> Unit): () -> Unit {
    val context = LocalContext.current
    val latest = rememberUpdatedState(onResult)
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) readBarcode(context, uri) { latest.value(it) }
    }
    return remember(gallery) { { gallery.launch("image/*") } }
}

/** Reads the first barcode in the picture at [uri], answering on the main thread. */
fun readBarcode(context: Context, uri: Uri, onResult: (BarcodeImageResult) -> Unit) {
    val image = runCatching { InputImage.fromFilePath(context, uri) }.getOrNull()
        ?: return onResult(BarcodeImageResult.Unreadable)
    val scanner = BarcodeScanning.getClient()
    scanner.process(image)
        .addOnSuccessListener { codes ->
            val code = codes.firstNotNullOfOrNull { it.rawValue?.takeIf { v -> v.isNotBlank() } }
            onResult(if (code != null) BarcodeImageResult.Found(code) else BarcodeImageResult.NoBarcode)
        }
        .addOnFailureListener { onResult(BarcodeImageResult.NoBarcode) }
        .addOnCompleteListener { scanner.close() }
}
