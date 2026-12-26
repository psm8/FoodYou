package com.maksimowiczm.foodyou.capabilities.foodtoadd

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantityUpdateService
import com.maksimowiczm.foodyou.common.domain.food.InitialQuantityCalculator
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import kotlinx.serialization.Serializable

/**
 * A food that was chosen but is not saved yet.
 *
 * @property readyWeight what a whole recipe weighs once cooked, null for any other food.
 */
@Serializable
data class FoodToAdd(
    val snapshot: MeasuredFoodSnapshot,
    val isLiquid: Boolean,
    val readyWeight: Weight? = null,
)

/**
 * Starts with one package when the size is known, because that is how food is bought. For a recipe
 * that is the whole recipe, because that is how it is cooked.
 */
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
