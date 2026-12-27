package com.maksimowiczm.foodyou.features.privacy

import androidx.compose.runtime.*

/** @property isDeletingPhotos whether the photo server still has to delete all photos. */
@Immutable
data class PrivacyPreferences(
    val allowOpenFoodFacts: Boolean,
    val allowFoodDataCentralUSDA: Boolean,
    val isOpenFoodFactsSignedIn: Boolean,
    val isPhotoServerSetUp: Boolean,
    val isDeletingPhotos: Boolean,
)
