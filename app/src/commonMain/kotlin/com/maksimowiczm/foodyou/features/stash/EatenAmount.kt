package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.capabilities.foodtoadd.withQuantityOrNull
import com.maksimowiczm.foodyou.common.domain.WeightUnit
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.InitialQuantityCalculator
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.Quantity
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
import com.maksimowiczm.foodyou.common.domain.food.amount
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.food.type
import com.maksimowiczm.foodyou.shared.ui.utility.formatCompact
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.hasLessThan
import com.maksimowiczm.foodyou.stash.domain.withWeight

internal val Batch.isLiquid: Boolean
    get() = snapshot.quantity.absoluteQuantity is AbsoluteQuantity.Volume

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
    if (food != null && !hasLessThan(food.quantity)) return suggested

    // A tiny rest of a big package is shown as zero packages, which cannot be eaten.
    val left = amountLeft
    return if (left.shownAmount == "0") left.absoluteQuantity.inOfferedUnit() else left.toQuantity()
}

/** The amount field has no milligrams or micrograms, which package sizes can have. */
private fun AbsoluteQuantity.inOfferedUnit(): AbsoluteQuantity =
    if (type == QuantityType.Gram) forceWeight().inUnit(WeightUnit.Grams).toAbsoluteQuantity()
    else this

/** The [typed] food, or exactly what is left when that is shown as the same amount. */
internal fun Batch.eatenFood(typed: MeasuredFoodSnapshot): MeasuredFoodSnapshot =
    typed.copy(quantity = typed.quantity.asAllOfOrNull(amountLeft) ?: typed.quantity)

/**
 * Exactly [everything] in the unit of this amount, or null when that is shown as another amount.
 * Shown amounts are rounded, so an untouched one would otherwise leave a crumb or take too much.
 */
internal fun FoodSnapshotQuantity.asAllOfOrNull(
    everything: FoodSnapshotQuantity
): FoodSnapshotQuantity? =
    withWeight(everything.absoluteQuantity.forceWeight()).takeIf { it.shownAmount == shownAmount }

private val FoodSnapshotQuantity.shownAmount: String
    get() = toQuantity().amount.formatCompact()
