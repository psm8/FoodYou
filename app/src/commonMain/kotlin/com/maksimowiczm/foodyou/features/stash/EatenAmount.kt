package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.InitialQuantityCalculator
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.Quantity
import com.maksimowiczm.foodyou.common.domain.food.amount
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.shared.ui.utility.formatCompact
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.hasLessThan
import com.maksimowiczm.foodyou.stash.domain.withWeight

/** Decides which units are offered, as on the form of a new diary entry. */
internal val Batch.isLiquid: Boolean
    get() {
        val quantity = snapshot.quantity
        if (quantity is FoodSnapshotQuantity.Volume) return true

        // That form offers only weights for other foods, even if their package is in milliliters.
        val isOwnProduct = snapshot.id is FoodSnapshotId.UserProduct
        val size = quantity.servingQuantity ?: quantity.packageQuantity
        return isOwnProduct && size is AbsoluteQuantity.Volume
    }

/** What the form of a new diary entry starts with, or everything when less is left. */
internal fun Batch.amountToEat(): Quantity {
    val suggested =
        InitialQuantityCalculator.calculate(
            servingQuantity = snapshot.quantity.servingQuantity,
            packageQuantity = snapshot.quantity.packageQuantity,
            isLiquid = isLiquid,
        )
    // Null for a serving or package size of zero, which remote products can have.
    val food = snapshot.withQuantityOrNull(suggested)
    return if (food == null || hasLessThan(food.quantity)) amountLeft.toQuantity() else suggested
}

/**
 * The [typed] food, or exactly what is left when that is shown as the same amount. Shown amounts
 * are rounded, so the batch would otherwise keep a crumb or seem to have too little.
 */
internal fun Batch.eatenFood(typed: MeasuredFoodSnapshot): MeasuredFoodSnapshot {
    val everything = typed.quantity.withWeight(amountLeft.absoluteQuantity.forceWeight())
    val isEverything = everything.shownAmount == typed.quantity.shownAmount
    return if (isEverything) typed.copy(quantity = everything) else typed
}

private val FoodSnapshotQuantity.shownAmount: String
    get() = toQuantity().amount.formatCompact()
