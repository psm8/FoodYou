package com.maksimowiczm.foodyou.features.photologging

import androidx.compose.runtime.*
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.capabilities.foodtoadd.withQuantityOrNull
import com.maksimowiczm.foodyou.common.domain.FileUri
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.CompositeFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.Quantity
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
import com.maksimowiczm.foodyou.common.domain.food.ServingQuantity
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.toQuantityOrNull
import com.maksimowiczm.foodyou.common.domain.food.totalWeight
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.photologging.domain.LooseFoodMatch
import com.maksimowiczm.foodyou.photologging.domain.PhotoPurpose
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.RecipePortion
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import com.maksimowiczm.foodyou.photologging.domain.ingredientWeight
import com.maksimowiczm.foodyou.photologging.domain.recipePortion
import com.maksimowiczm.foodyou.stash.domain.StashSource
import io.github.psm8.kcalibi.assumedeating.PhotoMeaning
import io.github.psm8.kcalibi.assumedeating.scaleTolerance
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
    val canSave: Boolean = photos.all { it.isComplete }

    /** Whether the photos of this food say that its stash has or had more than it should have. */
    fun isMoreThanExpected(photo: ScalePhotoUiState): Boolean {
        val expected = photo.meaning?.expected ?: return false
        val onScale = photos.filter { it.isCheckOfSameFood(photo) }.sumOf { it.grams }
        return onScale - expected.grams >= scaleTolerance.grams
    }

    private fun ScalePhotoUiState.isCheckOfSameFood(other: ScalePhotoUiState): Boolean =
        (meaning?.purpose == PhotoPurpose.Left || meaning?.purpose == PhotoPurpose.ThrownAway) &&
            meaning.stash == other.meaning?.stash &&
            food?.snapshot?.id == other.food?.snapshot?.id

    private val ScalePhotoUiState.grams: Double
        get() = measuredFood?.quantity?.absoluteQuantity?.forceWeight()?.grams ?: 0.0
}

/**
 * @property id the diary entry the photo can become.
 * @property photo null until it is stored.
 * @property isFoodUnsure whether another food than the recognised [food] can fit too.
 * @property isLoadingFood whether a loose food is looked up or a picked food is still loading.
 * @property looseFoodMatches the matches for a recognised loose food, best first.
 * @property amount what the scale shows in [amountType], null when it is not known.
 * @property isAmountInvalid whether text that is no number was entered instead of [amount].
 * @property isServingChosen whether the user chose servings over the weight of a recipe, null when
 *   the user chose neither.
 * @property chosenStashSource null when the user chose none.
 * @property meaning null while the food is not known.
 * @property purchase the food to add as new with how long it lasts, null while that is open.
 */
@Immutable
data class ScalePhotoUiState(
    val id: FoodDiaryEntryId,
    val photo: FileUri?,
    val reading: PhotoReading,
    val food: FoodToAdd?,
    val isFoodUnsure: Boolean,
    val isLoadingFood: Boolean,
    val looseFoodMatches: List<LooseFoodMatch>,
    val amount: Double?,
    val isAmountInvalid: Boolean,
    val isServingChosen: Boolean?,
    val chosenStashSource: StashSource?,
    val meaning: PhotoMeaning?,
    val purchase: FoodToAdd?,
) {
    val isEaten: Boolean = meaning?.purpose == PhotoPurpose.Eaten

    /** A scale shows grams, and a millilitre of a liquid counts as a gram. */
    val amountType: QuantityType =
        if (food?.isLiquid == true) QuantityType.Milliliter else QuantityType.Gram

    private val amountOnScale: Quantity? = amountType.toQuantityOrNull(amount)

    /** The weighed portion of a recipe, null for any other food. */
    val portion: RecipePortion? =
        (amountOnScale as? AbsoluteQuantity.Weight)?.let { food?.recipePortionOrNull(it.weight) }

    /** Whether [portion] is logged as servings instead of its weight. Only food eaten can be. */
    val isServingUsed: Boolean =
        isEaten && (isServingChosen ?: (portion?.isNearWholeServings == true))

    /** Whether one serving is suggested because a recipe was photographed away from the scale. */
    val isServingWithoutScale: Boolean =
        isEaten &&
            reading is PhotoReading.Done &&
            reading.recognition.isWithoutScale &&
            amount == null &&
            !isAmountInvalid &&
            food?.recipeServingWeight != null

    val isWeightUnread: Boolean =
        reading is PhotoReading.Done &&
            reading.recognition.weight == null &&
            amount == null &&
            !isServingWithoutScale

    val otherMatches: List<LooseFoodMatch> = looseFoodMatches.filter { it.id != food?.snapshot?.id }

    private val quantity: Quantity? =
        when {
            isServingWithoutScale -> ServingQuantity(1.0)
            portion == null -> amountOnScale
            isServingUsed -> ServingQuantity(portion.servings)
            else -> portion.weight.toAbsoluteQuantity()
        }

    /** The food with its amount to save, null while the food or a usable amount is missing. */
    val measuredFood: MeasuredFoodSnapshot? = quantity?.let {
        food?.snapshot?.withQuantityOrNull(it)
    }

    /** What can be saved, null while the food can still change without the user. */
    val foodToSave: MeasuredFoodSnapshot? = measuredFood.takeIf {
        reading != PhotoReading.InProgress && !isLoadingFood
    }

    /** Whether nothing is missing for what the photo means. */
    val isComplete: Boolean =
        foodToSave != null &&
            when (meaning?.purpose) {
                null -> false
                PhotoPurpose.Eaten -> true
                PhotoPurpose.Left,
                PhotoPurpose.ThrownAway -> meaning.stash != null
                // How long it lasts was answered for another amount otherwise.
                PhotoPurpose.New -> purchase?.snapshot == foodToSave
            }
}

/** Null for a food that is not a recipe, and for a recipe that weighs nothing. */
private val FoodToAdd.recipeServingWeight: Weight?
    get() =
        snapshot.quantity.servingQuantity?.forceWeight()?.takeIf {
            snapshot.snapshot is CompositeFoodSnapshot && it > 0.grams
        }

private fun FoodToAdd.recipePortionOrNull(shown: Weight): RecipePortion? {
    val recipe = snapshot.snapshot as? CompositeFoodSnapshot ?: return null
    val servingWeight = recipeServingWeight ?: return null
    return recipePortion(
        weight = ingredientWeight(shown, recipe.components.totalWeight, readyWeight),
        servingWeight = servingWeight,
    )
}
