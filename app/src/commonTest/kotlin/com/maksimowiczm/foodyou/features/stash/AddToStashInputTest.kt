package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
import com.maksimowiczm.foodyou.common.domain.food.ServingQuantity
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import kotlin.test.Test
import kotlin.test.assertEquals

class AddToStashInputTest {
    private val solid = listOf(QuantityType.Gram, QuantityType.Ounce)
    private val liquid = listOf(QuantityType.Milliliter, QuantityType.FluidOunce)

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
