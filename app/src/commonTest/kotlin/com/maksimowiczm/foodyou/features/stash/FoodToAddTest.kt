package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.SearchResult
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.ServingQuantity
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProduct
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProductId
import com.maksimowiczm.foodyou.userproduct.domain.UserProductBarcode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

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

    @Test
    fun findByBarcode_ownProductAndOpenFoodFacts_isOwnProduct() {
        val own = userProduct("123")

        assertEquals(
            FoodSnapshotId.UserProduct(own.id),
            findByBarcode("123", listOf(own), listOf(openFoodFactsProduct("123"))),
        )
    }

    @Test
    fun findByBarcode_resultsOfAnEarlierSearch_isNull() {
        assertNull(
            findByBarcode("123", listOf(userProduct("999")), listOf(openFoodFactsProduct("456")))
        )
    }

    private fun userProduct(barcode: String) =
        SearchResult.UserProduct(
            id = Uuid.random(),
            name = FoodName(fallback = "Bread"),
            brand = null,
            barcode = UserProductBarcode(barcode),
            note = null,
            image = null,
            nutritionFacts = NutritionFacts(),
            servingQuantity = null,
            packageQuantity = null,
            isLiquid = false,
        )

    private fun openFoodFactsProduct(barcode: String) =
        OpenFoodFactsProduct(
            id = OpenFoodFactsProductId(barcode),
            name = FoodName(fallback = "Bread"),
            brand = null,
            nutritionFacts = NutritionFacts(),
            servingQuantity = null,
            packageQuantity = null,
            thumbnail = null,
            image = null,
            source = "",
        )
}
