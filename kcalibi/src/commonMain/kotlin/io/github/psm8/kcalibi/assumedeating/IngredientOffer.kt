@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.sum
import com.maksimowiczm.foodyou.stash.domain.EntryStashes
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.cook
import com.maksimowiczm.foodyou.stash.domain.food
import com.maksimowiczm.foodyou.stash.domain.withWeight

/**
 * The [ingredients] a new dish can take out of the [stashes], with what is really there of each.
 *
 * @property isShort whether a stash has less of one than the dish needs.
 */
data class IngredientOffer(
    val ingredients: List<MeasuredFoodSnapshot>,
    val stashes: List<Stash>,
    val isShort: Boolean,
)

/**
 * What saving the [dish] would take out after the dishes in [cookedBefore] took theirs, or null
 * when no stash has any of it.
 */
fun EntryStashes.offerIngredients(
    dish: MeasuredFoodSnapshot,
    cookedBefore: List<MeasuredFoodSnapshot>,
): IngredientOffer? {
    val before = cook(cookedBefore).after
    val (used, _, isShort) = before.cook(listOf(dish))
    if (used.isEmpty()) return null

    val batches = before.batches.filter { it.id in used }
    val stashIds = batches.map { it.stashId }.toSet()
    return IngredientOffer(
        ingredients =
            batches
                .groupBy { it.snapshot.id.food }
                .values
                .map { ofFood ->
                    val food = ofFood.last().snapshot
                    val weight = ofFood.map { used.getValue(it.id) }.sum()
                    food.copy(quantity = food.quantity.withWeight(weight))
                },
        stashes = stashes.filter { it.id in stashIds },
        isShort = isShort,
    )
}
