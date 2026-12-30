package io.github.psm8.kcalibi.shopreceipts

import kotlin.test.Test
import kotlin.test.assertEquals

class ShopProblemTest {
    @Test
    fun loginThatCannotBeReadOrSaved_isExpired_becauseLoggingInAgainHelps() {
        assertEquals(ShopProblem.LoginExpired, BiedronkaError.NotConnected.toShopProblem())
        assertEquals(ShopProblem.LoginExpired, BiedronkaError.LoginNotSaved.toShopProblem())
    }
}
