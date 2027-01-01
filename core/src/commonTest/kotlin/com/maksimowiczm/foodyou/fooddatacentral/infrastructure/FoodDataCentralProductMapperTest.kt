package com.maksimowiczm.foodyou.fooddatacentral.infrastructure

import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.network.model.DetailedFood
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.network.model.DetailedFoodNutrient
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.network.model.DetailedNutrient
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.network.model.Nutrient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FoodDataCentralProductMapperTest {
    @Test
    fun `negative nutrient values are skipped`() {
        val product =
            FoodDataCentralProductMapper()
                .foodDataCentralProductEntity(
                    DetailedFood(
                        fdcId = 1,
                        description = "Test food",
                        dataType = "Foundation",
                        foodNutrients =
                            listOf(
                                DetailedFoodNutrient(
                                    nutrient =
                                        DetailedNutrient(
                                            number = Nutrient.PROTEIN.number,
                                            name = "Protein",
                                            unit = "g",
                                        ),
                                    amount = -0.1,
                                ),
                                DetailedFoodNutrient(
                                    nutrient =
                                        DetailedNutrient(
                                            number = Nutrient.ENERGY.number,
                                            name = "Energy",
                                            unit = "kcal",
                                        ),
                                    amount = -0.1,
                                ),
                            ),
                    )
                )

        assertNull(product.nutrients.proteins)
        assertNull(product.nutrients.energy)
    }

    @Test
    fun `tiny negative nutrient values are treated as zero`() {
        val product =
            FoodDataCentralProductMapper()
                .foodDataCentralProductEntity(
                    DetailedFood(
                        fdcId = 1,
                        description = "Test food",
                        dataType = "Foundation",
                        foodNutrients =
                            listOf(
                                DetailedFoodNutrient(
                                    nutrient =
                                        DetailedNutrient(
                                            number = Nutrient.PROTEIN.number,
                                            name = "Protein",
                                            unit = "g",
                                        ),
                                    amount = -1e-10,
                                ),
                                DetailedFoodNutrient(
                                    nutrient =
                                        DetailedNutrient(
                                            number = Nutrient.ENERGY.number,
                                            name = "Energy",
                                            unit = "kcal",
                                        ),
                                    amount = -1e-10,
                                ),
                            ),
                    )
                )

        assertEquals(0.0, product.nutrients.proteins)
        assertEquals(0.0, product.nutrients.energy)
    }

    @Test
    fun `package size is found only in units that American labels use`() {
        val sizes =
            listOf("4.5 oz/128 g", "2,268 kg", "5 LBS/2,268 kg", "1,893 L", "6 x 1 L")
                .associateWith {
                    val mapper = FoodDataCentralProductMapper()
                    val food =
                        DetailedFood(
                            fdcId = 1,
                            description = "Test food",
                            dataType = "Branded",
                            packageWeight = it,
                            foodNutrients = emptyList(),
                        )
                    mapper
                        .foodDataCentralProduct(mapper.foodDataCentralProductEntity(food))
                        .packageQuantity
                }

        val expected = sizes.mapValues { null } + ("4.5 oz/128 g" to 128.grams.toAbsoluteQuantity())
        assertEquals(expected, sizes)
    }
}
