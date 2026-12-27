package com.maksimowiczm.foodyou.features.photologging

import androidx.compose.runtime.*
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.capabilities.foodtoadd.withQuantityOrNull
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
import com.maksimowiczm.foodyou.common.domain.food.toQuantityOrNull
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.photologging.domain.LooseFoodMatch
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import com.maksimowiczm.foodyou.stash.domain.StashSource
import kotlinx.datetime.LocalDateTime

sealed interface PhotoReading {
    data object InProgress : PhotoReading

    data class Failed(val error: PhotoServerError) : PhotoReading

    data class Done(val recognition: Recognition) : PhotoReading
}

/**
 * @property isFoodUnsure whether another food than the recognised [food] can fit too.
 * @property isLoadingFood whether a loose food is looked up or a picked food is still loading.
 * @property looseFoodMatches the matches for a recognised loose food, best first.
 * @property amount how much of [food] there is in [amountType], null when it is not known.
 * @property chosenStashSource null when the user chose none.
 */
@Immutable
data class ScalePhotoUiState(
    val photo: ByteArray,
    val reading: PhotoReading,
    val food: FoodToAdd?,
    val isFoodUnsure: Boolean,
    val isLoadingFood: Boolean,
    val looseFoodMatches: List<LooseFoodMatch>,
    val amount: Double?,
    val profileId: ProfileId,
    val meals: List<Meal>,
    val selectedMeal: Meal,
    val dateTime: LocalDateTime,
    val chosenStashSource: StashSource?,
) {
    /** A scale shows grams, and a millilitre of a liquid counts as a gram. */
    val amountType: QuantityType =
        if (food?.isLiquid == true) QuantityType.Milliliter else QuantityType.Gram

    val isWeightUnread: Boolean =
        reading is PhotoReading.Done && reading.recognition.weight == null && amount == null

    val otherMatches: List<LooseFoodMatch> = looseFoodMatches.filter { it.id != food?.snapshot?.id }

    /** The food with its amount in the form, null while the food or a usable amount is missing. */
    val measuredFood: MeasuredFoodSnapshot? =
        amountType.toQuantityOrNull(amount)?.let { food?.snapshot?.withQuantityOrNull(it) }

    /** What can be logged, null while the food can still change without the user. */
    val foodToSave: MeasuredFoodSnapshot? = measuredFood.takeIf {
        reading != PhotoReading.InProgress && !isLoadingFood
    }
}
