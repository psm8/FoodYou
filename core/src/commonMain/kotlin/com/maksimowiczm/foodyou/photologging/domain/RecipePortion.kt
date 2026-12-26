package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import kotlin.math.abs
import kotlin.math.round

/** How far a usual serving can be off because of cutting and pouring, as a part of one serving. */
private const val USUAL_SERVING_TOLERANCE = 0.15

/**
 * A weighed amount of a recipe, which can be logged by its weight or as whole servings.
 *
 * @property weight the weight of the ingredients.
 * @property servings the whole servings closest to [weight], at least one.
 * @property isUsualServing whether [weight] is so close to [servings] that they are suggested.
 */
data class RecipePortion(val weight: Weight, val servings: Double, val isUsualServing: Boolean)

/** @param servingWeight the weight of the ingredients in one serving, more than zero. */
fun recipePortion(weight: Weight, servingWeight: Weight): RecipePortion {
    val servings = round(weight / servingWeight).coerceAtLeast(1.0)
    // In grams, because rounding errors in the number of servings would leave out exactly 15%.
    val difference = abs(weight.grams - servings * servingWeight.grams)
    return RecipePortion(
        weight = weight,
        servings = servings,
        isUsualServing = difference <= servingWeight.grams * USUAL_SERVING_TOLERANCE,
    )
}

/**
 * The weight of the ingredients in a recipe that weighs [shown] on a scale.
 *
 * @param totalWeight the weight of all ingredients of the recipe.
 */
fun ingredientWeight(shown: Weight, totalWeight: Weight, readyWeight: Weight?): Weight =
    if (readyWeight == null) shown else shown * (totalWeight / readyWeight)
