package io.github.psm8.kcalibi.shopreceipts

import kotlin.test.Test
import kotlin.test.assertEquals

class BiedronkaLoginTest {
    /** The example in appendix B of RFC 7636. */
    @Test
    fun pkceChallenge_verifierOfTheStandard_isItsChallenge() {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            pkceChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
    }

    @Test
    fun loginCodeOrNull_redirect_takesTheCodeFromTheQueryElseTheFragment() {
        fun code(rest: String) = loginCodeOrNull("app://cma20.biedronka.pl$rest")

        assertEquals("made.up", code("?session_state=1&code=made.up"))
        assertEquals("made.up", code("#session_state=1&code=made.up"))
        assertEquals("query", code("/?code=query#code=fragment"))
        assertEquals(null, code("?error=access_denied"))
    }
}
