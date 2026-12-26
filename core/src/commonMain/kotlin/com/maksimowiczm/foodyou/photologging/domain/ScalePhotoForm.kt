package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId

/**
 * The food to log and how much of it, null when not known yet.
 *
 * @property amount in grams, or in millilitres for a liquid: a millilitre counts as a gram.
 */
data class ScalePhotoForm(val foodId: FoodSnapshotId? = null, val amount: Double? = null) {
    /** What the photo does not tell keeps what the user filled in. */
    fun filledInFrom(recognition: Recognition) =
        ScalePhotoForm(
            foodId = (recognition.food as? RecognisedFood.Listed)?.id ?: foodId,
            amount = recognition.weight?.grams ?: amount,
        )
}
