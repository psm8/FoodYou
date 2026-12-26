package com.maksimowiczm.foodyou.common.domain.food

import com.maksimowiczm.foodyou.common.domain.grams
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QuantityTypeTest {
    @Test
    fun toQuantityOrNull_zeroGrams_isZeroGrams() {
        assertEquals(0.grams.toAbsoluteQuantity(), QuantityType.Gram.toQuantityOrNull(0.0))
    }

    @Test
    fun toQuantityOrNull_minusOne_isNullForEveryType() {
        QuantityType.entries.forEach { assertNull(it.toQuantityOrNull(-1.0)) }
    }

    @Test
    fun toQuantityOrNull_infinity_isNullForEveryType() {
        QuantityType.entries.forEach { assertNull(it.toQuantityOrNull(Double.POSITIVE_INFINITY)) }
    }
}
