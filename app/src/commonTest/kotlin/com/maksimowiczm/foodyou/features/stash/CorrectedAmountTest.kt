package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class CorrectedAmountTest {
    @Test
    fun correctedAmount_isInTheUnitOfTheBatch() {
        val grams = FoodSnapshotQuantity.Weight(500.grams, null, null)
        val milliliters = FoodSnapshotQuantity.Volume(500.milliliters, null, null)
        val servings = FoodSnapshotQuantity.Serving(3.0, 300.grams.toAbsoluteQuantity(), null)

        assertEquals(grams.copy(150.grams), batch(grams).correctedAmountOrNull("150"))
        assertEquals(
            milliliters.copy(150.milliliters),
            batch(milliliters).correctedAmountOrNull("150"),
        )
        assertEquals(packages(1.5), batch(packages(2.0)).correctedAmountOrNull("1.5"))
        assertEquals(servings.copy(4.0), batch(servings).correctedAmountOrNull("4"))
        assertEquals(packages(0.0), batch(packages(2.0)).correctedAmountOrNull("0"))
    }

    @Test
    fun correctedAmount_emptyNegativeOrNoNumber_isNull() {
        listOf("", "-", "-5", "NaN", "Infinity").forEach {
            assertNull(batch(packages(2.0)).correctedAmountOrNull(it), it)
        }
    }

    @Test
    fun correctedAmount_sameAsShown_isNullDespiteRounding() {
        val third = batch(packages(5.0 / 3))

        assertEquals("1.67", third.shownAmountLeft)
        assertNull(third.correctedAmountOrNull("1.67"))
        assertNull(third.correctedAmountOrNull("1.670"))
    }

    @Test
    fun correctedAmount_restShownAsZero_canBeCleared() {
        val almostNothing = batch(packages(0.004))

        assertEquals("0", almostNothing.shownAmountLeft)
        assertEquals(packages(0.0), almostNothing.correctedAmountOrNull("0"))
    }

    @Test
    fun amountText_batchDroppedFrom200To150_followsItUnlessEdited() {
        val batch = batch(FoodSnapshotQuantity.Weight(150.grams, null, null))

        val untouched = batch.amountText("200", prefilled = "200")

        assertEquals("150", untouched)
        assertNull(batch.correctedAmountOrNull(untouched))
        assertEquals("180", batch.amountText("180", prefilled = "200"))
    }

    private fun packages(count: Double) =
        FoodSnapshotQuantity.Package(count, null, 500.grams.toAbsoluteQuantity())

    private fun batch(quantity: FoodSnapshotQuantity) =
        Batch(
            id = BatchId(),
            stashId = StashId(),
            snapshot =
                MeasuredFoodSnapshot(
                    TrackedLeafFoodSnapshot(
                        id = FoodSnapshotId.OpenFoodFacts("123"),
                        name = FoodName(fallback = "Bread"),
                        brand = null,
                        image = null,
                        nutritionFacts = NutritionFacts(),
                    ),
                    quantity,
                ),
            addedAt = Instant.fromEpochMilliseconds(0),
        )
}
