package com.maksimowiczm.foodyou.features.photologging

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

/** Takes one photo. [onPhoto] gets it as an upright JPEG, small enough for the photo server. */
@Composable
expect fun ScalePhotoCamera(
    onPhoto: (ByteArray) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
)
