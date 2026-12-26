package com.maksimowiczm.foodyou.shared.ui.barcodescanner

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.maksimowiczm.foodyou.shared.ui.camera.CameraScreen
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
actual fun CameraBarcodeScannerScreen(
    onBarcodeScan: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val hapticFeedback = LocalHapticFeedback.current

    CameraScreen(
        onClose = onClose,
        request = stringResource(Res.string.neutral_barcode_scanner_camera_request),
        rationale = stringResource(Res.string.neutral_barcode_scanner_camera_request_rationale),
        redirectToSettings =
            stringResource(Res.string.neutral_barcode_scanner_camera_request_redirect_to_settings),
        modifier = modifier,
    ) {
        CameraBarcodeScanner(
            onBarcodeScan = {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                onBarcodeScan(it)
            }
        )
    }
}
