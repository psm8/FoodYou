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
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.photologging.domain.PhotoPurpose
import com.maksimowiczm.foodyou.photologging.domain.RecognisedFood
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import io.github.psm8.kcalibi.assumedeating.PhotoMeaning
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.datetime.LocalDateTime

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

        assertEquals(200.grams, state.eatenWeight)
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
        assertEquals(137.grams, state(slicedBread(), amount = 137.0).eatenWeight)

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
            state(stew, amount = 450.0).eatenWeight!!.grams,
            absoluteTolerance = 0.001,
        )

    @Test
    fun cookedStewLeftAt600g_is400gOfIngredientsAndNotServings() {
        val state = state(stew, amount = 600.0, purpose = PhotoPurpose.Left)

        assertEquals(400.0, state.eatenWeight!!.grams, absoluteTolerance = 0.001)
        assertFalse(state.isServingUsed)
    }

    @Test
    fun sandwichLeftWithoutAScale_hasNoWeight() {
        val state =
            state(sandwich, amount = null, isWithoutScale = true, purpose = PhotoPurpose.Left)

        assertNull(state.measuredFood)
        assertTrue(state.isWeightUnread)
    }

    @Test
    fun twoPacksOf60gLeftOf100g_areMoreThanTheStashShouldHave() {
        val stash = Stash(StashId(), "Home")
        fun left(grams: Double) =
            state(slicedBread(), grams, purpose = PhotoPurpose.Left)
                .copy(meaning = PhotoMeaning(PhotoPurpose.Left, listOf(stash), stash, 100.grams))

        fun isMore(vararg photos: ScalePhotoUiState) =
            photoList(photos.toList()).isMoreThanExpected(photos.first())

        assertFalse(isMore(left(60.0)))
        assertFalse(isMore(left(104.0)))
        assertTrue(isMore(left(60.0), left(60.0)))
    }

    private fun photoList(photos: List<ScalePhotoUiState>): PhotoListUiState {
        val meal = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
        val time = LocalDateTime(2026, 1, 9, 13, 0)
        return PhotoListUiState(photos, ProfileId(), listOf(meal), meal, time)
    }

    private val ScalePhotoUiState.eatenWeight: Weight?
        get() = (measuredFood?.quantity as? FoodSnapshotQuantity.Weight)?.absoluteWeight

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
                    Recognition(Uuid.random(), RecognisedFood.UnknownMeal, null, isWithoutScale)
                ),
            food = food,
            isFoodUnsure = false,
            isLoadingFood = false,
            looseFoodMatches = emptyList(),
            amount = amount,
            isAmountInvalid = false,
            isServingChosen = null,
            chosenStashSource = null,
            meaning = PhotoMeaning(purpose, emptyList(), stash = null, expected = null),
            purchase = null,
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
