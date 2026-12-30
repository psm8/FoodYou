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
    fun `package size of a multipack is the size of all pieces`() {
        assertEquals(400.0.grams.toAbsoluteQuantity(), packageQuantity("4 x 100 g"))
        assertEquals(9000.0.milliliters.toAbsoluteQuantity(), packageQuantity("6x1.5 l"))
        assertEquals(1980.0.milliliters.toAbsoluteQuantity(), packageQuantity("6 × 33 cl"))
    }

    @Test
    fun `package size is unknown when the text is not clearly a size`() {
        listOf(
                "4 x",
                "4 x 100",
                "0 x 100 g",
                "2 x 3 x 100 g",
                "1,5 x 100 g",
                "4 x 1,000 g",
                "4 pieces",
            )
            .forEach { assertNull(packageQuantity(it), it) }
    }

    /** As the app reads a product that is saved on the phone. */
    private fun packageQuantity(quantity: String): AbsoluteQuantity? {
        val mapper = OpenFoodFactsProductMapper()
        val saved = mapper.toEntity(OpenFoodFactsProductNetwork(code = "123", quantity = quantity))
        return mapper.toModel(saved).packageQuantity
    }
}
