package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import kotlin.math.abs
import kotlin.math.round

/** How far whole servings can be off because of cutting and pouring, as a part of one serving. */
private const val WHOLE_SERVINGS_TOLERANCE = 0.15

/** [weight] is that of the ingredients. [servings] are the closest whole ones, at least one. */
data class RecipePortion(val weight: Weight, val servings: Double, val isNearWholeServings: Boolean)

/** [servingWeight] must be more than zero. */
fun recipePortion(weight: Weight, servingWeight: Weight): RecipePortion {
    val servings = round(weight / servingWeight).coerceAtLeast(1.0)
    // In grams, because rounding errors in the number of servings would leave out exactly 15%.
    val difference = abs(weight.grams - servings * servingWeight.grams)
    return RecipePortion(
        weight = weight,
        servings = servings,
        isNearWholeServings = difference <= servingWeight.grams * WHOLE_SERVINGS_TOLERANCE,
    )
}

/** What the ingredients weigh when the recipe shows [shown] on the scale. */
fun ingredientWeight(shown: Weight, totalWeight: Weight, readyWeight: Weight?): Weight =
    if (readyWeight == null) shown else shown * (totalWeight / readyWeight)
