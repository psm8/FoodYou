package com.maksimowiczm.foodyou.features.photologging

import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.capabilities.foodtoadd.foodToAdd
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.ServingQuantity
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.features.stash.FoodFromStash
import com.maksimowiczm.foodyou.features.stash.after
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.photologging.domain.PhotoPurpose
import com.maksimowiczm.foodyou.photologging.domain.RecognisedFood
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.EntryStashes
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.preview
import io.github.psm8.kcalibi.assumedeating.ChosenPlan
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.assumedeating.PurposeAndStash
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone

class ScalePhotoUiStateTest {
    private val bread =
        TrackedLeafFoodSnapshot(
            id = FoodSnapshotId.OpenFoodFacts("1"),
            name = FoodName(fallback = "Bread"),
            brand = null,
            image = null,
            nutritionFacts = NutritionFacts(),
        )
    private val sandwich = recipe("Sandwich", servings = 1.0, ingredients = bread(135.0))
    private val stew =
        recipe("Stew", servings = 4.0, ingredients = bread(800.0), readyWeight = 1200.grams)

    @Test
    fun sandwichWithoutAScale_isOneServingMarkedNoScale() {
        val state = state(sandwich, amount = null, isWithoutScale = true)

        assertEquals(ServingQuantity(1.0), state.measuredFood?.quantity?.toQuantity())
        assertTrue(state.isServingWithoutScale)
        assertFalse(state.isWeightUnread)
    }

    @Test
    fun sandwichWithoutAScale_weightEntered_isLoggedByThatWeight() {
        val state = state(sandwich, amount = 200.0, isWithoutScale = true)

        assertEquals(200.grams, state.weightToSave)
        assertFalse(state.isServingWithoutScale)
    }

    @Test
    fun sandwichOnAnUnreadableScale_hasNoWeight() {
        val state = state(sandwich, amount = null, isWithoutScale = false)

        assertNull(state.measuredFood)
        assertTrue(state.isWeightUnread)
    }

    @Test
    fun breadWithoutAScale_hasNoWeightEvenIfItsServingIsKnown() {
        val state = state(slicedBread(), amount = null, isWithoutScale = true)

        assertNull(state.measuredFood)
        assertTrue(state.isWeightUnread)
    }

    @Test
    fun breadNearItsServing_isLoggedByItsWeight() =
        assertEquals(137.grams, state(slicedBread(), amount = 137.0).weightToSave)

    @Test
    fun cookedStewAt300g_isOneServing() =
        assertEquals(
            ServingQuantity(1.0),
            state(stew, amount = 300.0).measuredFood?.quantity?.toQuantity(),
        )

    @Test
    fun cookedStewAt450g_isLoggedAs300gOfIngredients() =
        assertEquals(
            300.0,
            state(stew, amount = 450.0).weightToSave!!.grams,
            absoluteTolerance = 0.001,
        )

    @Test
    fun cookedStewLeftAt600g_is400gOfIngredientsAndNotServings() {
        val state = state(stew, amount = 600.0, purpose = PhotoPurpose.Left)

        assertEquals(400.0, state.weightToSave!!.grams, absoluteTolerance = 0.001)
        assertFalse(state.isServingUsed)
    }

    @Test
    fun stewLeftAt650gInA50gContainer_is400gOfIngredients() {
        val state = state(stew, amount = 650.0, purpose = PhotoPurpose.Left).inAPackOf(50.0)

        assertEquals(400.0, state.weightToSave!!.grams, absoluteTolerance = 0.001)
    }

    @Test
    fun stewEatenAt350gInA50gContainer_isOneServing() {
        val state = state(stew, amount = 350.0).inAPackOf(50.0)

        assertEquals(ServingQuantity(1.0), state.measuredFood?.quantity?.toQuantity())
        assertEquals(1.0, state.portion?.servings)
    }

    @Test
    fun milkAt232gInA32gCarton_is200Millilitres() {
        val milk = slicedBread().copy(isLiquid = true)

        assertEquals(
            FoodSnapshotQuantity.Volume(200.milliliters, 135.grams.toAbsoluteQuantity(), null),
            state(milk, amount = 232.0).inAPackOf(32.0).measuredFood?.quantity,
        )
    }

    @Test
    fun packAsHeavyAsTheScaleShows_cannotBeSavedUntilTheUserDecides() {
        val state = state(slicedBread(), amount = 82.0).inAPackOf(82.0)

        assertFalse(state.isComplete)
        assertEquals(82.grams, state.copy(isSubtractionChosen = false).weightToSave)
    }

    @Test
    fun sandwichInItsPackWithoutAScale_isOneServingThatCanGetAPackagingWeight() {
        val state = state(sandwich, amount = null, isWithoutScale = true).inAPackOf(12.0)

        assertEquals(ServingQuantity(1.0), state.measuredFood?.quantity?.toQuantity())
        assertEquals(12.grams, state.packaging?.weight)
        assertEquals(false, state.packaging?.isTooHeavy)
    }

    @Test
    fun sandwichLeftWithoutAScale_hasNoWeight() {
        val state =
            state(sandwich, amount = null, isWithoutScale = true, purpose = PhotoPurpose.Left)

        assertNull(state.measuredFood)
        assertTrue(state.isWeightUnread)
    }

    @Test
    fun eatenPhotoThatIsSaved_isNotTakenFromTheStashAgainForTheNextOne() {
        val saved = state(slicedBread(), amount = 60.0).copy(isSaved = true)
        val unsaved = state(slicedBread(), amount = 10.0)
        val next = state(slicedBread(), amount = 40.0)
        val list = photoList(saved, unsaved, next)

        assertEquals(
            listOf(FoodFromStash(unsaved.measuredFood!!, chosen = null)),
            list.savedBefore(next).eaten,
        )
    }

    @Test
    fun eatenBreadNextToSandwichesThatTakeAllOfIt_isNotTakenFromTheStash() {
        val eaten = state(slicedBread(), amount = 100.0)
        val sandwiches = state(sandwich, amount = 540.0, purpose = PhotoPurpose.New)
        val purchase =
            Purchase(sandwiches.measuredFood!!, ChosenPlan(), ChosenPlan(), takesIngredients = true)
        val added = sandwiches.copy(purchase = purchase)
        val home = Stash(StashId(), "Home")
        val at = Instant.parse("2026-01-09T12:00:00Z")
        val stashes =
            EntryStashes(
                listOf(home),
                listOf(Batch(BatchId(), home.id, bread(500.0).single(), at)),
                released = emptySet(),
            )
        fun takenFrom(list: PhotoListUiState): List<Stash> {
            fun entry(food: MeasuredFoodSnapshot) =
                FoodDiaryEntry(FoodDiaryEntryId(), setOf(ProfileId()), food, at, mealId = null)
            return stashes
                .after(list.savedBefore(eaten), TimeZone.UTC, ::entry)
                .preview(entry(eaten.measuredFood!!), saved = null, chosen = null, TimeZone.UTC)
                .stashes
        }

        assertEquals(listOf(home), takenFrom(photoList(eaten)))
        assertEquals(emptyList(), takenFrom(photoList(eaten, added)))
        assertEquals(listOf(home), takenFrom(photoList(eaten, added.copy(isSaved = true))))
    }

    private fun photoList(vararg photos: ScalePhotoUiState): PhotoListUiState {
        val meal = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
        return PhotoListUiState(
            photos.toList(),
            ProfileId(),
            listOf(meal),
            meal,
            LocalDateTime(2026, 1, 9, 13, 0),
        )
    }

    private val ScalePhotoUiState.weightToSave: Weight?
        get() = (measuredFood?.quantity as? FoodSnapshotQuantity.Weight)?.absoluteWeight

    /** The same photo with packaging of this many [grams] seen on the scale. */
    private fun ScalePhotoUiState.inAPackOf(grams: Double): ScalePhotoUiState {
        val recognition = (reading as PhotoReading.Done).recognition
        return copy(
            reading =
                PhotoReading.Done(recognition.copy(weight = amount?.grams, hasPackaging = true)),
            packagingWeight = grams.grams,
        )
    }

    private fun state(
        food: FoodToAdd,
        amount: Double?,
        isWithoutScale: Boolean = false,
        purpose: PhotoPurpose = PhotoPurpose.Eaten,
    ) =
        ScalePhotoUiState(
            id = FoodDiaryEntryId(),
            photo = null,
            reading =
                PhotoReading.Done(
                    Recognition(
                        Uuid.random(),
                        RecognisedFood.UnknownMeal,
                        null,
                        isWithoutScale,
                        hasPackaging = false,
                    )
                ),
            food = food,
            isFoodUnsure = false,
            isLoadingFood = false,
            looseFoodMatches = emptyList(),
            amount = amount,
            isAmountInvalid = false,
            isServingChosen = null,
            chosenStashSource = null,
            purposeAndStash = PurposeAndStash(purpose, emptyList(), stash = null),
            purchase = null,
            isSaved = false,
            packagingWeight = null,
            isSubtractionChosen = null,
        )

    private fun bread(grams: Double) =
        listOf(MeasuredFoodSnapshot(bread, FoodSnapshotQuantity.Weight(grams.grams, null, null)))

    private fun slicedBread() =
        foodToAdd(
            food = bread,
            servingQuantity = 135.grams.toAbsoluteQuantity(),
            packageQuantity = null,
            isLiquid = false,
        )
}
