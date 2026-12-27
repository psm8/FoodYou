package com.maksimowiczm.foodyou.openfoodfacts.infrastructure.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

class OpenFoodFactsProductNetworkTest {
    @Test
    fun `reads a product with categories and labels as lists`() {
        val product =
            Json.decodeFromString<OpenFoodFactsProductNetwork>(
                """
                {
                    "code": "0009800895007",
                    "product_name": "Nutella",
                    "brands": ["xx:Nutella"],
                    "categories": ["en:snacks", "en:sweet-snacks"],
                    "labels": ["en:no-gluten"]
                }
                """
            )

        assertEquals("Nutella", product.localizedNames[""])
        assertEquals(listOf("xx:Nutella"), product.brands)
    }
}
