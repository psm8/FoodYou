package com.maksimowiczm.foodyou.features.photologging

import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.photologging.domain.MAX_LONG_SIDE
import com.maksimowiczm.foodyou.photologging.domain.scaleToFit
import com.maksimowiczm.foodyou.shared.ui.camera.CameraScreen
import foodyou.app.generated.resources.*
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.jetbrains.compose.resources.stringResource

private const val JPEG_QUALITY = 90

@Composable
actual fun ScalePhotoCamera(
    onPhoto: (ByteArray) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val request = stringResource(Res.string.neutral_scale_photo_camera_request)
    CameraScreen(
        onClose = onClose,
        request = request,
        rationale = request,
        redirectToSettings = request,
        modifier = modifier,
    ) {
        Viewfinder(onPhoto)
    }
}

@Composable
private fun Viewfinder(onPhoto: (ByteArray) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val preview = remember { Preview.Builder().build() }
    val imageCapture = remember {
        ImageCapture.Builder().setResolutionSelector(resolutionSelector()).build()
    }
    DisposableEffect(lifecycleOwner) {
        val cameraProvider = ProcessCameraProvider.getInstance(context).get()
        cameraProvider.unbindAll()
        val _ =
            cameraProvider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                imageCapture,
            )
        onDispose { cameraProvider.unbindAll() }
    }

    var isTaking by remember { mutableStateOf(false) }
    var hasFailed by remember { mutableStateOf(false) }
    val takePhoto: () -> Unit = {
        isTaking = true
        hasFailed = false
        scope.launch {
            try {
                onPhoto(imageCapture.takeJpeg())
            } catch (e: ImageCaptureException) {
                Logger.e(e) { "Could not take a scale photo" }
                hasFailed = true
            } finally {
                isTaking = false
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = {
                PreviewView(it).apply {
                    // Shows the whole photo, so that the display of the scale is not cut off.
                    scaleType = PreviewView.ScaleType.FIT_CENTER
                    // The default draws on a surface of its own, which ignores the fade between
                    // screens.
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    preview.surfaceProvider = surfaceProvider
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        Column(
            modifier =
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (hasFailed)
                Text(
                    text = stringResource(Res.string.error_photo_not_taken),
                    modifier = Modifier.padding(bottom = 16.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge,
                )
            FilledIconButton(
                onClick = takePhoto,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(IconButtonDefaults.largeContainerSize()),
                enabled = !isTaking,
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoCamera,
                    contentDescription = stringResource(Res.string.action_take_scale_photo),
                )
            }
        }
    }
}

/**
 * Asks for a photo of about the size that is sent. The default is the largest photo the camera can
 * take, which only makes shrinking it slower.
 */
private fun resolutionSelector() =
    ResolutionSelector.Builder()
        .setResolutionStrategy(
            ResolutionStrategy(
                Size(MAX_LONG_SIDE, MAX_LONG_SIDE * 3 / 4),
                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
            )
        )
        .build()

private suspend fun ImageCapture.takeJpeg(): ByteArray = suspendCancellableCoroutine { taken ->
    takePicture(
        Dispatchers.Default.asExecutor(),
        object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val jpeg =
                    try {
                        image.use { it.toUprightJpeg() }
                    } catch (e: Throwable) {
                        // Errors too: a large photo can need more memory than there is.
                        val message = "Could not convert the photo"
                        onError(ImageCaptureException(ImageCapture.ERROR_UNKNOWN, message, e))
                        return
                    }
                taken.resume(jpeg)
            }

            override fun onError(exception: ImageCaptureException) =
                taken.resumeWithException(exception)
        },
    )
}

/** Turns the pixels instead of adding a note on how to turn them, and drops all other notes. */
private fun ImageProxy.toUprightJpeg(): ByteArray {
    val photo = toBitmap()
    val scale = scaleToFit(photo.width, photo.height)
    val matrix =
        Matrix().apply {
            postScale(scale, scale)
            postRotate(imageInfo.rotationDegrees.toFloat())
        }
    val upright = Bitmap.createBitmap(photo, 0, 0, photo.width, photo.height, matrix, true)
    return ByteArrayOutputStream().use {
        check(upright.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)) {
            "Could not write the photo as JPEG"
        }
        it.toByteArray()
    }
}
