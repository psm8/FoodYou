package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable

/**
 * What a scale photo shows.
 *
 * @property photoId what the photo server calls the photo. It is needed to confirm it.
 * @property weight null when it cannot be read or there is no scale. With the packaging, if the
 *   food was weighed in it.
 * @property hasPackaging whether the food was weighed in its packaging.
 */
@Serializable
data class Recognition(
    val photoId: Uuid,
    val food: RecognisedFood,
    val weight: Weight?,
    val isWithoutScale: Boolean,
    val hasPackaging: Boolean = false,
)

@Serializable
sealed interface RecognisedFood {
    /** @property isUnsure whether another food can fit too. */
    @Serializable
    data class Listed(val id: FoodSnapshotId.Tracked, val isUnsure: Boolean) : RecognisedFood

    /** Food without a pack or recipe that was not listed, by its English [name]. */
    @Serializable data class Loose(val name: String) : RecognisedFood

    /** A product in its pack that was not listed. */
    @Serializable data object UnknownPackage : RecognisedFood

    /** A prepared meal that was not listed. */
    @Serializable data object UnknownMeal : RecognisedFood
}
