package com.maksimowiczm.foodyou.app.infrastructure

import java.io.File
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FoodYouConfigTest {

    // Read by reflection, so that a link added later is checked too.
    private val texts: Map<String, String> =
        FoodYouConfig("1.2.3").let { config ->
            FoodYouConfig::class
                .java
                .declaredMethods
                .filter { it.returnType == String::class.java && it.parameterCount == 0 }
                .associate { it.name to it.invoke(config) as String }
        }

    @Test
    fun `only the credit link contains an address of the original project`() {
        // The first one is in its GitHub owner, website and email.
        val originalAddresses = listOf("maksimowicz", "crowdin.com/project/food-you")

        val found =
            (texts - "getOriginalAppUri").filterValues { text ->
                originalAddresses.any { text.contains(it, ignoreCase = true) }
            }

        assertEquals(emptyMap(), found)
    }

    @Test
    fun `food databases are told the name, version and repository of Kcalibi`() {
        assertEquals("Kcalibi/1.2.3 (https://github.com/psm8/kcalibi)", texts["getUserAgent"])
    }

    @Test
    fun `every link is a valid https address`() {
        val links = texts - setOf("getVersionName", "getUserAgent")

        val invalid = links.filterValues { link ->
            val uri = runCatching { URI(link) }.getOrNull()
            uri?.scheme != "https" || uri.host == null
        }

        assertEquals(emptyMap(), invalid)
    }

    @Test
    fun `the privacy policy the app opens is a file of this repository`() {
        val config = FoodYouConfig("1.2.3")
        val path = config.privacyPolicyUri.removePrefix("${config.sourceCodeUri}/blob/main/")

        assertTrue(File("..", path).isFile, "no file $path")
    }
}
