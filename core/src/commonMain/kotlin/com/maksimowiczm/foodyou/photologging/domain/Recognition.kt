package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId

/** What a scale photo shows. [weight] is null when it cannot be read or there is no scale. */
data class Recognition(val food: RecognisedFood, val weight: Weight?)

sealed interface RecognisedFood {
    data class Listed(val id: FoodSnapshotId.Tracked) : RecognisedFood

    /** Food without a pack or recipe that was not listed, by its English [name]. */
    data class Loose(val name: String) : RecognisedFood

    /** A product in its pack that was not listed. */
    data object UnknownPackage : RecognisedFood

    /** A prepared meal that was not listed. */
    data object UnknownMeal : RecognisedFood
}
