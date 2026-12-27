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
import com.maksimowiczm.foodyou.features.stash.FoodFromStash
import com.maksimowiczm.foodyou.features.stash.SavedBefore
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
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.assumedeating.PurposeAndStash
import io.github.psm8.kcalibi.assumedeating.StashComparison
import io.github.psm8.kcalibi.packaging.PackagingOnScale
import io.github.psm8.kcalibi.packaging.packagingOnScale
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

    /**
     * What saving takes from the stashes before the food of the eaten [photo]: all new dishes in
     * the list come first, and then the eaten food in its order.
     */
    internal fun savedBefore(photo: ScalePhotoUiState) =
        SavedBefore(
            cooked = photos.takingIngredients(),
            eaten =
                photos
                    .takeWhile { it.id != photo.id }
                    .filter { it.isEaten && !it.isSaved }
                    .mapNotNull { before ->
                        before.measuredFood?.let { FoodFromStash(it, before.chosenStashSource) }
                    },
        )

    /** The new dishes that take their ingredients out of the stashes before the [photo] does. */
    internal fun cookedBefore(photo: ScalePhotoUiState): List<MeasuredFoodSnapshot> =
        photos.takeWhile { it.id != photo.id }.takingIngredients()

    private fun List<ScalePhotoUiState>.takingIngredients() = filter {
        it.purposeAndStash?.purpose == PhotoPurpose.New && !it.isSaved
    }
        .mapNotNull { it.purchase }
        .filter { it.takesIngredients }
        .map { it.food }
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
 * @property purposeAndStash null while the food is not known.
 * @property purchase the food to add as new with how long it lasts, null while that is open.
 * @property isSaved whether it was saved before the app was closed. Changes come too late then.
 * @property comparison null when the photo is not compared with a stash.
 * @property packagingWeight what the empty pack of the [food] weighs, null when that is not known.
 * @property isSubtractionChosen whether the user chose to subtract the packaging, null when the
 *   user did not choose.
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
    val purposeAndStash: PurposeAndStash?,
    val purchase: Purchase?,
    val isSaved: Boolean,
    val comparison: StashComparison? = null,
    val packagingWeight: Weight? = null,
    val isSubtractionChosen: Boolean? = null,
) {
    val isEaten: Boolean = purposeAndStash?.purpose == PhotoPurpose.Eaten

    /** A scale shows grams, and a millilitre of a liquid counts as a gram. */
    val amountType: QuantityType =
        if (food?.isLiquid == true) QuantityType.Milliliter else QuantityType.Gram

    private val weightOnScale: Weight? =
        (QuantityType.Gram.toQuantityOrNull(amount) as? AbsoluteQuantity.Weight)?.weight

    /** Null when the photo shows none, and while the food or the weight is not known. */
    val packaging: PackagingOnScale? =
        if (food == null || weightOnScale == null) null
        else
            packagingOnScale(
                shown = weightOnScale,
                recognition = (reading as? PhotoReading.Done)?.recognition,
                packagingWeight = packagingWeight,
                isSubtractionChosen = isSubtractionChosen,
            )

    /** The food alone, without its packaging. */
    private val foodOnScale: Quantity? =
        amountType.toQuantityOrNull(if (packaging == null) amount else packaging.foodWeight?.grams)

    /** The weighed portion of a recipe, null for any other food. */
    val portion: RecipePortion? =
        (foodOnScale as? AbsoluteQuantity.Weight)?.let { food?.recipePortionOrNull(it.weight) }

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
            portion == null -> foodOnScale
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

    /** Whether nothing is missing for what the photo means, or nothing has to be saved. */
    val isComplete: Boolean =
        isSaved ||
            foodToSave != null &&
                when (purposeAndStash?.purpose) {
                    null -> false
                    PhotoPurpose.Eaten -> true
                    PhotoPurpose.Left,
                    PhotoPurpose.ThrownAway -> purposeAndStash.stash != null
                    // How long it lasts was answered for another amount otherwise.
                    PhotoPurpose.New -> purchase?.food == foodToSave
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
