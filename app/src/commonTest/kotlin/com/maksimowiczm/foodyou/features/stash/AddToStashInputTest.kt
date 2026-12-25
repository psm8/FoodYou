package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
import com.maksimowiczm.foodyou.common.domain.food.ServingQuantity
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AddToStashInputTest {
    private val bread =
        TrackedLeafFoodSnapshot(
            id = FoodSnapshotId.OpenFoodFacts("123"),
            name = FoodName(fallback = "Bread"),
            brand = null,
            image = null,
            nutritionFacts = NutritionFacts(),
        )
    private val solid = listOf(QuantityType.Gram, QuantityType.Ounce)
    private val liquid = listOf(QuantityType.Milliliter, QuantityType.FluidOunce)

    private fun measured(
        amount: Double?,
        type: QuantityType,
        packageQuantity: AbsoluteQuantity? = null,
    ) = measuredFoodOrNull(bread, amount, type, servingQuantity = null, packageQuantity)

    @Test
    fun measuredFood_twoPackages_keepsPackages() {
        val size = 500.grams.toAbsoluteQuantity()

        assertEquals(
            MeasuredFoodSnapshot(bread, FoodSnapshotQuantity.Package(2.0, null, size)),
            measured(2.0, QuantityType.Package, size),
        )
    }

    @Test
    fun measuredFood_missingPackageSize_isNull() {
        assertNull(measured(1.0, QuantityType.Package))
    }

    @Test
    fun measuredFood_missingServingSize_isNull() {
        assertNull(measured(1.0, QuantityType.Serving))
    }

    @Test
    fun measuredFood_packageSizeOfZero_isNull() {
        assertNull(measured(1.0, QuantityType.Package, 0.grams.toAbsoluteQuantity()))
    }

    @Test
    fun measuredFood_zeroAmount_isNull() {
        assertNull(measured(0.0, QuantityType.Gram))
    }

    @Test
    fun measuredFood_negativeOrInfiniteAmount_isNull() {
        assertNull(measured(-1.0, QuantityType.Gram))
        assertNull(measured(Double.POSITIVE_INFINITY, QuantityType.Gram))
    }

    @Test
    fun supportedQuantity_packageSizeRemoved_fallsBackTo100g() {
        assertEquals(
            100.grams.toAbsoluteQuantity(),
            supportedQuantity(PackageQuantity(1.0), solid, null, null),
        )
    }

    @Test
    fun supportedQuantity_servingSizeRemovedFromLiquid_fallsBackTo100ml() {
        assertEquals(
            100.milliliters.toAbsoluteQuantity(),
            supportedQuantity(ServingQuantity(1.0), liquid, null, null),
        )
    }

    @Test
    fun supportedQuantity_supportedType_isKept() {
        assertEquals(
            PackageQuantity(3.0),
            supportedQuantity(
                PackageQuantity(3.0),
                solid + QuantityType.Package,
                servingQuantity = null,
                packageQuantity = 500.grams.toAbsoluteQuantity(),
            ),
        )
    }
}
