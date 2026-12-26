package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.capabilities.foodtoadd.measuredFoodOrNull
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.InitialQuantityCalculator
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.Quantity
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
import com.maksimowiczm.foodyou.common.domain.food.amount
import com.maksimowiczm.foodyou.common.domain.food.type

/**
 * [quantity], or the food's default when its size was removed and [types] no longer has its unit.
 */
internal fun supportedQuantity(
    quantity: Quantity,
    types: List<QuantityType>,
    servingQuantity: AbsoluteQuantity?,
    packageQuantity: AbsoluteQuantity?,
): Quantity =
    if (quantity.type in types) quantity
    else
        InitialQuantityCalculator.calculate(
            servingQuantity = servingQuantity,
            packageQuantity = packageQuantity,
            isLiquid = QuantityType.Milliliter in types,
        )

/** This food in another amount, or null when that amount cannot be used. */
internal fun MeasuredFoodSnapshot.withQuantityOrNull(quantity: Quantity): MeasuredFoodSnapshot? =
    measuredFoodOrNull(
        food = snapshot,
        amount = quantity.amount,
        type = quantity.type,
        servingQuantity = this.quantity.servingQuantity,
        packageQuantity = this.quantity.packageQuantity,
    )
