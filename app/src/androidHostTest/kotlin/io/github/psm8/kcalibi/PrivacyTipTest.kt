package io.github.psm8.kcalibi

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class PrivacyTipTest {

    // An update of the original can bring back its translations, which promise that all data stays
    // private.
    @Test
    fun `only English and Polish have a privacy tip`() {
        val languages =
            checkNotNull(File("src/commonMain/composeResources").listFiles())
                .filter { it.name.startsWith("values") }
                .filter { "\"onboarding_privacy_tip\"" in File(it, "strings.xml").readText() }
                .map { it.name }
                .toSet()

        assertEquals(setOf("values", "values-pl-rPL"), languages)
    }
}
