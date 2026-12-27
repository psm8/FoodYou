package com.maksimowiczm.foodyou.capabilities.foodtoadd

import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.ServingQuantity
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import kotlin.test.Test
import kotlin.test.assertEquals

class FoodToAddTest {
    private val bread =
        TrackedLeafFoodSnapshot(
            id = FoodSnapshotId.OpenFoodFacts("123"),
            name = FoodName(fallback = "Bread"),
            brand = null,
            image = null,
            nutritionFacts = NutritionFacts(),
        )
    private val serving = 40.grams.toAbsoluteQuantity()

    @Test
    fun foodToAdd_servingAndPackageKnown_startsWithOnePackage() {
        val food = foodToAdd(bread, serving, 500.grams.toAbsoluteQuantity(), isLiquid = false)

        assertEquals(PackageQuantity(1.0), food.snapshot.quantity.toQuantity())
    }

    @Test
    fun foodToAdd_onlyServingKnown_startsWithOneServing() {
        val food = foodToAdd(bread, serving, null, isLiquid = false)

        assertEquals(ServingQuantity(1.0), food.snapshot.quantity.toQuantity())
    }
}
