package com.maksimowiczm.foodyou.photologging.infrastructure

import kotlinx.serialization.Serializable

@Serializable
internal data class ConfirmationNetwork(
    val foodId: String,
    val diaryEntryId: String?,
    val grams: Double,
    val meaning: String,
)
