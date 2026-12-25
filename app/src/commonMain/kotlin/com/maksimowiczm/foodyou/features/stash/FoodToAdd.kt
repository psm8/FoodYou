package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.SearchResult
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantityUpdateService
import com.maksimowiczm.foodyou.common.domain.food.InitialQuantityCalculator
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProduct
import kotlinx.serialization.Serializable

/** A food on the list that is not saved to a stash yet. */
@Serializable data class FoodToAdd(val snapshot: MeasuredFoodSnapshot, val isLiquid: Boolean)

/** Starts with one package when the size is known, because that is how food is bought. */
internal fun foodToAdd(
    food: FoodSnapshot,
    servingQuantity: AbsoluteQuantity?,
    packageQuantity: AbsoluteQuantity?,
    isLiquid: Boolean,
): FoodToAdd {
    val quantity =
        if (packageQuantity != null) PackageQuantity(1.0)
        else InitialQuantityCalculator.calculate(servingQuantity, packageQuantity, isLiquid)

    return FoodToAdd(
        snapshot =
            MeasuredFoodSnapshot(
                snapshot = food,
                quantity =
                    FoodSnapshotQuantityUpdateService.map(
                        quantity = quantity,
                        servingQuantity = servingQuantity,
                        packageQuantity = packageQuantity,
                    ),
            ),
        isLiquid = isLiquid,
    )
}

/** The food with exactly this [barcode] in the search results. The user's own product wins. */
internal fun findByBarcode(
    barcode: String,
    userFood: List<SearchResult>,
    openFoodFacts: List<OpenFoodFactsProduct>,
): FoodSnapshotId.Tracked? =
    userFood
        .filterIsInstance<SearchResult.UserProduct>()
        .find { it.barcode?.value == barcode }
        ?.let { FoodSnapshotId.UserProduct(it.id) }
        ?: openFoodFacts
            .find { it.id.barcode == barcode }
            ?.let { FoodSnapshotId.OpenFoodFacts(it.id.barcode) }
