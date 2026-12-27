package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.grams
import kotlin.test.Test
import kotlin.test.assertEquals

class RecipePortionTest {
    @Test
    fun recipePortion_nearWholeServingsOf135g_isNearThatManyServings() {
        assertEquals(RecipePortion(137.grams, 1.0, isNearWholeServings = true), sandwich(137))
        assertEquals(RecipePortion(272.grams, 2.0, isNearWholeServings = true), sandwich(272))
    }

    @Test
    fun recipePortion_200gWithServingsOf135g_isNotNearWholeServings() =
        assertEquals(RecipePortion(200.grams, 1.0, isNearWholeServings = false), sandwich(200))

    @Test
    fun recipePortion_severalServings_areStillWithin15PercentOfOneServing() {
        // 15% of one serving is 20.25 g, however many there are.
        assertEquals(RecipePortion(425.grams, 3.0, isNearWholeServings = true), sandwich(425))
        assertEquals(RecipePortion(426.grams, 3.0, isNearWholeServings = false), sandwich(426))
        assertEquals(RecipePortion(385.grams, 3.0, isNearWholeServings = true), sandwich(385))
        assertEquals(RecipePortion(384.grams, 3.0, isNearWholeServings = false), sandwich(384))
    }

    @Test
    fun recipePortion_exactly15PercentOff_isNearWholeServings() =
        listOf(85, 115, 185, 215).forEach {
            assertEquals(
                true,
                recipePortion(it.grams, servingWeight = 100.grams).isNearWholeServings,
                "$it g",
            )
        }

    @Test
    fun recipePortion_lessThanOneServing_isNeverZeroServings() {
        assertEquals(RecipePortion(115.grams, 1.0, isNearWholeServings = true), sandwich(115))
        assertEquals(RecipePortion(114.grams, 1.0, isNearWholeServings = false), sandwich(114))
        assertEquals(RecipePortion(10.grams, 1.0, isNearWholeServings = false), sandwich(10))
    }

    @Test
    fun ingredientWeight_300gOf1200gCookedFrom800g_isOneOfFourServings() {
        val weight = ingredientWeight(300.grams, totalWeight = 800.grams, readyWeight = 1200.grams)

        assertEquals(200.0, weight.grams, absoluteTolerance = 0.001)
        val portion = recipePortion(weight, servingWeight = 200.grams)
        assertEquals(1.0 to true, portion.servings to portion.isNearWholeServings)
    }

    private fun sandwich(grams: Int) = recipePortion(grams.grams, servingWeight = 135.grams)
}
