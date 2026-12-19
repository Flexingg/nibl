package com.bytelog.app.ui.logging

import android.net.Uri
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.bytelog.app.ui.diary.LoadingSpinner
import java.io.File

/**
 * A full-screen camera for a photo to send to the AI (a meal, a nutrition label). It opens on the camera, with the
 * gallery a tap away in the top corner, like the burst scanner. Pinch to zoom and tap to focus come from CameraX.
 * If the camera can't be started, [onUnavailable] is called so the caller can fall back to the system camera.
 */
@Composable
internal fun PhotoCameraDialog(
    title: String,
    output: File,
    onPhoto: (Uri) -> Unit,
    onGallery: () -> Unit,
    onUnavailable: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val latestPhoto = rememberUpdatedState(onPhoto)
    val latestUnavailable = rememberUpdatedState(onUnavailable)
    var capturing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf<String?>(null) }
    val controller = remember {
        LifecycleCameraController(context).apply { setEnabledUseCases(CameraController.IMAGE_CAPTURE) }
    }
    DisposableEffect(lifecycle) {
        controller.bindToLifecycle(lifecycle)
        controller.initializationFuture.addListener({
            if (runCatching { controller.initializationFuture.get() }.isFailure) latestUnavailable.value()
        }, ContextCompat.getMainExecutor(context))
        onDispose { controller.unbind() }
    }

    fun shoot() {
        if (capturing) return
        capturing = true
        failed = null
        output.parentFile?.mkdirs()
        controller.takePicture(
            ImageCapture.OutputFileOptions.Builder(output).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    capturing = false
                    latestPhoto.value(Uri.fromFile(output))
                }

                override fun onError(e: ImageCaptureException) {
                    capturing = false
                    failed = "Couldn't take the photo. Try again, or pick one from your gallery."
                }
            }
        )
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                modifier = Modifier.matchParentSize(),
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        this.controller = controller
                    }
                }
            )

            PhotoControls(title, capturing, failed, onClose, onGallery, ::shoot)
        }
    }
}

/** Keep the controls inside the usable window, independently of the CameraX preview surface. */
@Composable
internal fun PhotoControls(
    title: String,
    capturing: Boolean,
    failed: String?,
    onClose: () -> Unit,
    onGallery: () -> Unit,
    shoot: () -> Unit
) {
    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        // Close on the left, the gallery on the right
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))) {
                Icon(Icons.Default.Close, contentDescription = "Close the camera", tint = Color.White)
            }
            Text(
                title, color = Color.White, fontFamily = com.bytelog.app.ui.theme.SaltDisplay, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
            IconButton(onClick = onGallery, modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f))) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = "Pick a photo from your gallery", tint = Color.White)
            }
        }

        failed?.let {
            Text(
                it, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.Center).padding(24.dp).clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }

        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(180.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f)))),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .border(4.dp, Color.White, CircleShape)
                    .clickable(enabled = !capturing, onClick = shoot)
                    .semantics { contentDescription = "Take the photo" }
                    .padding(8.dp)
                    .clip(CircleShape)
                    .background(if (capturing) Color.White.copy(alpha = 0.5f) else Color.White),
                contentAlignment = Alignment.Center
            ) {
                if (capturing) LoadingSpinner(modifier = Modifier.size(26.dp), color = Color.Black, strokeWidth = 3.dp)
            }
        }
    }
}
