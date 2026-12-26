package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId

/**
 * What a scale photo shows.
 *
 * @property weight null when it cannot be read or there is no scale.
 * @property isWithoutScale whether there is no scale on the photo.
 */
data class Recognition(
    val food: RecognisedFood,
    val weight: Weight?,
    val isWithoutScale: Boolean = false,
)

sealed interface RecognisedFood {
    /** @property isUnsure whether another food can fit too. */
    data class Listed(val id: FoodSnapshotId.Tracked, val isUnsure: Boolean) : RecognisedFood

    /** Food without a pack or recipe that was not listed, by its English [name]. */
    data class Loose(val name: String) : RecognisedFood

    /** A product in its pack that was not listed. */
    data object UnknownPackage : RecognisedFood

    /** A prepared meal that was not listed. */
    data object UnknownMeal : RecognisedFood
}
