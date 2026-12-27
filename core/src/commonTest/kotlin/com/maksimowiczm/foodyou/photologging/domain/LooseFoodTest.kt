package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import kotlin.test.Test
import kotlin.test.assertEquals

class LooseFoodTest {
    @Test
    fun matching_tomato_leavesOutSoupAndPutsRawBeforeProcessed() {
        assertEquals(
            listOf("Tomato, raw", "Tomato, dried", "Tomato, dried, in oil, drained"),
            matches(
                "tomato",
                "Risotto with tomatoes, homemade",
                "Tomato ketchup",
                "Tomato soup",
                "Tomato, dried, in oil, drained",
                "Tomato, dried",
                "Tomato, raw",
            ),
        )
    }

    @Test
    fun matching_pluralNamesOfFoodDataCentral_areFound() {
        assertEquals(
            listOf("Tomatoes, red, ripe, raw"),
            matches("tomato", "Tomatoes, red, ripe, raw"),
        )
        assertEquals(listOf("Peaches, yellow, raw"), matches("peach", "Peaches, yellow, raw"))
        assertEquals(listOf("Cherries, sweet, raw"), matches("cherry", "Cherries, sweet, raw"))
    }

    @Test
    fun matching_redBellPepper_isFoundByItsDescriptionButNotInGreen() {
        assertEquals(
            listOf("Bell pepper, red, raw"),
            matches("red bell pepper", "Bell pepper, green, raw", "Bell pepper, red, raw"),
        )
    }

    @Test
    fun matching_kiwi_isFoundAsKiwiFruit() {
        assertEquals(listOf("Kiwi fruit, raw"), matches("kiwi", "Kiwi fruit, raw", "Fruit salad"))
    }

    private fun matches(name: String, vararg foods: String) =
        foods
            .mapIndexed { index, food ->
                LooseFood(FoodSnapshotId.FoodDataCentral(index), FoodName(fallback = food))
            }
            .matching(name)
            .map { it.name.fallback }
}
