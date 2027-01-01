package com.maksimowiczm.foodyou.features.privacy

import androidx.compose.runtime.*

/**
 * @property isDeletingPhotos whether the photo server still has to delete all photos.
 * @property receiptsDeletion null when the user did not just ask for it.
 */
@Immutable
data class PrivacyPreferences(
    val allowOpenFoodFacts: Boolean,
    val allowFoodDataCentralUSDA: Boolean,
    val isOpenFoodFactsSignedIn: Boolean,
    val isPhotoServerSetUp: Boolean,
    val isDeletingPhotos: Boolean,
    val receiptsDeletion: ReceiptsDeletion?,
)

/** What became of deleting everything that the photo server knows about receipts. */
enum class ReceiptsDeletion {
    Waiting,
    Done,
}
