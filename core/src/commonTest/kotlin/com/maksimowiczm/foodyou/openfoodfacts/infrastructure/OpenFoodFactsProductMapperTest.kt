package com.maksimowiczm.foodyou.openfoodfacts.infrastructure

import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.openfoodfacts.infrastructure.network.Nutriments
import com.maksimowiczm.foodyou.openfoodfacts.infrastructure.network.OpenFoodFactsProductNetwork
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OpenFoodFactsProductMapperTest {
    @Test
    fun `negative nutrient values are skipped`() {
        val product =
            OpenFoodFactsProductMapper()
                .toModel(
                    OpenFoodFactsProductNetwork(
                        code = "123",
                        nutriments =
                            Nutriments(
                                proteins100g = -0.1,
                                energyKcal100g = -0.1,
                            ),
                    )
                )

        assertNull(product.nutritionFacts.proteins.value)
        assertNull(product.nutritionFacts.energy.value)
    }

    @Test
    fun `tiny negative nutrient values are treated as zero`() {
        val product =
            OpenFoodFactsProductMapper()
                .toModel(
                    OpenFoodFactsProductNetwork(
                        code = "123",
                        nutriments =
                            Nutriments(
                                proteins100g = -1e-10,
                                energyKcal100g = -1e-10,
                            ),
                    )
                )

        assertEquals(0.0, product.nutritionFacts.proteins.value?.grams)
        assertEquals(0.0, product.nutritionFacts.energy.value?.kilocalories)
    }

    @Test
    fun `package size is read in metric units with a decimal point or comma`() {
        val grams =
            mapOf(
                "400 g" to 400.0,
                "1 kg" to 1000.0,
                "1 kg." to 1000.0,
                "1\u00a0kg" to 1000.0,
                "0.5KG" to 500.0,
                "2 kilograms" to 2000.0,
                "0,5 kg" to 500.0,
                "0,125 kg" to 125.0,
                "1.000 kg" to 1000.0,
                "1,500 kg" to 1500.0,
                "12,25 g" to 12.25,
                "2.125 oz" to 2.125 * 28.3495,
            )
        val milliliters =
            mapOf(
                "1 l" to 1000.0,
                "1.5L" to 1500.0,
                "1,5 l" to 1500.0,
                "2 litres" to 2000.0,
                "0.330 l" to 330.0,
                "1,500 l" to 1500.0,
                "33 cl" to 330.0,
                "2 dl" to 200.0,
            )

        assertEquals(
            grams.mapValues { it.value.grams.toAbsoluteQuantity() },
            grams.mapValues { packageQuantity(it.key) },
        )
        assertEquals(
            milliliters.mapValues { it.value.milliliters.toAbsoluteQuantity() },
            milliliters.mapValues { packageQuantity(it.key) },
        )
    }

    @Test
    fun `package size of a multipack is the size of all pieces`() {
        assertEquals(400.0.grams.toAbsoluteQuantity(), packageQuantity("4 x 100 g"))
        assertEquals(400.0.grams.toAbsoluteQuantity(), packageQuantity("4 * 100 g"))
        assertEquals(9000.0.milliliters.toAbsoluteQuantity(), packageQuantity("6x1.5 l"))
        assertEquals(1980.0.milliliters.toAbsoluteQuantity(), packageQuantity("6 × 33 cl"))
    }

    @Test
    fun `package size is unknown when the text is not clearly a size`() {
        assertAllUnknown("4 x", "4 x 100", "0 x 100 g", "2 x 3 x 100 g", "1,5 x 100 g", "4 pieces")
    }

    @Test
    fun `package size is unknown when the point or comma can separate thousands`() {
        assertAllUnknown("1,000 g", "1,000 mg", "1,000.5 g", "1,5,5 g", "4 x 1,000 g", "1,000 ml")
        assertAllUnknown("1,500 cl", "1.500 cl", "1,500 dl", "1,000 oz")
        assertAllUnknown("1.000 g", "1.500 ml", "2 x 1.000 g", "0.500 g", "0,500 g")
    }

    @Test
    fun `serving size is read in the same units as the package size`() {
        val network = OpenFoodFactsProductNetwork(code = "123", servingSize = "0,25 l")

        val product = OpenFoodFactsProductMapper().toModel(network)

        assertEquals(250.0.milliliters.toAbsoluteQuantity(), product.servingQuantity)
    }

    private fun assertAllUnknown(vararg texts: String) =
        assertEquals(texts.associateWith { null }, texts.associateWith { packageQuantity(it) })

    /** As the app reads a product that is saved on the phone. */
    private fun packageQuantity(quantity: String): AbsoluteQuantity? {
        val mapper = OpenFoodFactsProductMapper()
        val saved = mapper.toEntity(OpenFoodFactsProductNetwork(code = "123", quantity = quantity))
        return mapper.toModel(saved).packageQuantity
    }
}
