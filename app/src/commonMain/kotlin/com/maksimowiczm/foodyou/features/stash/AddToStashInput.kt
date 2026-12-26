package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.InitialQuantityCalculator
import com.maksimowiczm.foodyou.common.domain.food.Quantity
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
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
