package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.ServingQuantity
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.hasLessThan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class EatenAmountTest {
    private val serving = 40.grams.toAbsoluteQuantity()
    private val liter = AbsoluteQuantity.Volume(1000.milliliters)
    private val barcode = FoodSnapshotId.OpenFoodFacts("123")
    private val ownProduct = FoodSnapshotId.UserProduct(Uuid.random())

    @Test
    fun amountToEat_enoughLeft_isOneServingOrWhatTheAddFormSuggests() {
        assertEquals(ServingQuantity(1.0), batch(packages(2.0, serving)).amountToEat())
        assertEquals(PackageQuantity(1.0), batch(packages(2.0)).amountToEat())
        assertEquals(100.grams.toAbsoluteQuantity(), batch(grams(500.0)).amountToEat())
        assertEquals(
            AbsoluteQuantity.Volume(100.milliliters),
            batch(FoodSnapshotQuantity.Volume(500.milliliters, null, null)).amountToEat(),
        )
    }

    @Test
    fun amountToEat_lessLeft_isEverythingInTheUnitOfTheBatch() {
        assertEquals(PackageQuantity(0.05), batch(packages(0.05, serving)).amountToEat())
        assertEquals(PackageQuantity(0.5), batch(packages(0.5)).amountToEat())
        assertEquals(70.grams.toAbsoluteQuantity(), batch(grams(70.0)).amountToEat())
    }

    @Test
    fun amountToEat_servingSizeOfZero_isEverything() {
        val zero = 0.grams.toAbsoluteQuantity()

        assertEquals(PackageQuantity(2.0), batch(packages(2.0, zero)).amountToEat())
    }

    @Test
    fun isLiquid_sameAsOnTheAddForm() {
        val bottle = FoodSnapshotQuantity.Package(1.0, null, liter)

        assertTrue(batch(bottle, ownProduct).isLiquid)
        assertFalse(batch(bottle, barcode).isLiquid)
        assertFalse(batch(packages(1.0), ownProduct).isLiquid)
        assertTrue(batch(FoodSnapshotQuantity.Volume(1.milliliters, null, null)).isLiquid)
    }

    @Test
    fun eatenFood_shownAsAllThatIsLeft_isExactlyThatInTheTypedUnit() {
        val roundedUp = batch(packages(5.0 / 3))
        val roundedDown = batch(packages(1.0 / 3))

        assertEquals(packages(5.0 / 3), roundedUp.eaten(packages(1.67)))
        assertFalse(roundedUp.hasLessThan(roundedUp.eaten(packages(1.67))))
        assertEquals(packages(1.0 / 3), roundedDown.eaten(packages(0.33)))
        assertFalse(roundedDown.hasLessThan(roundedDown.eaten(grams(166.67))))
        assertTrue(roundedDown.hasLessThan(grams(166.67)))
    }

    @Test
    fun eatenFood_otherAmount_isWhatWasTyped() {
        val batch = batch(packages(5.0 / 3))

        assertEquals(packages(1.66), batch.eaten(packages(1.66)))
        assertEquals(packages(3.0), batch.eaten(packages(3.0)))
        assertEquals(grams(200.0), batch.eaten(grams(200.0)))
    }

    private fun Batch.eaten(typed: FoodSnapshotQuantity) =
        eatenFood(snapshot.copy(quantity = typed)).quantity

    private fun grams(amount: Double) = FoodSnapshotQuantity.Weight(amount.grams, null, null)

    /** Packages of 500 g. */
    private fun packages(count: Double, serving: AbsoluteQuantity? = null) =
        FoodSnapshotQuantity.Package(count, serving, 500.grams.toAbsoluteQuantity())

    private fun batch(quantity: FoodSnapshotQuantity, id: FoodSnapshotId.Tracked = barcode) =
        Batch(
            id = BatchId(),
            stashId = StashId(),
            snapshot =
                MeasuredFoodSnapshot(
                    TrackedLeafFoodSnapshot(
                        id = id,
                        name = FoodName(fallback = "Food"),
                        brand = null,
                        image = null,
                        nutritionFacts = NutritionFacts(),
                    ),
                    quantity,
                ),
            addedAt = Instant.fromEpochMilliseconds(0),
        )
}
