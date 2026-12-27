package com.maksimowiczm.foodyou.features.photologging

import androidx.compose.runtime.*
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.capabilities.foodtoadd.withQuantityOrNull
import com.maksimowiczm.foodyou.common.domain.FileUri
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
import com.maksimowiczm.foodyou.common.domain.food.toQuantityOrNull
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import com.maksimowiczm.foodyou.stash.domain.StashSource
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable

@Serializable
sealed interface PhotoReading {
    @Serializable data object InProgress : PhotoReading

    @Serializable data class Failed(val error: PhotoServerError) : PhotoReading

    @Serializable data class Done(val recognition: Recognition) : PhotoReading
}

/** The photos taken together, which are logged for one meal and day. */
@Immutable
data class PhotoListUiState(
    val photos: List<ScalePhotoUiState>,
    val profileId: ProfileId,
    val meals: List<Meal>,
    val selectedMeal: Meal,
    val dateTime: LocalDateTime,
) {
    val canSave: Boolean = photos.all { it.foodToSave != null }
}

/**
 * @property id the diary entry the photo becomes.
 * @property photo null until it is stored.
 * @property isFoodUnsure whether another food than the recognised [food] can fit too.
 * @property isLoadingFood whether the user picked another food that is still loading.
 * @property amount how much of [food] there is in [amountType], null when it is not known.
 * @property chosenStashSource null when the user chose none.
 */
@Immutable
data class ScalePhotoUiState(
    val id: FoodDiaryEntryId,
    val photo: FileUri?,
    val reading: PhotoReading,
    val food: FoodToAdd?,
    val isFoodUnsure: Boolean,
    val isLoadingFood: Boolean,
    val amount: Double?,
    val chosenStashSource: StashSource?,
) {
    /** A scale shows grams, and a millilitre of a liquid counts as a gram. */
    val amountType: QuantityType =
        if (food?.isLiquid == true) QuantityType.Milliliter else QuantityType.Gram

    val isWeightUnread: Boolean =
        reading is PhotoReading.Done && reading.recognition.weight == null && amount == null

    /** The food with its amount in the form, null while the food or a usable amount is missing. */
    val measuredFood: MeasuredFoodSnapshot? =
        amountType.toQuantityOrNull(amount)?.let { food?.snapshot?.withQuantityOrNull(it) }

    /** What can be logged, null while the food can still change without the user. */
    val foodToSave: MeasuredFoodSnapshot? = measuredFood.takeIf {
        reading != PhotoReading.InProgress && !isLoadingFood
    }
}
