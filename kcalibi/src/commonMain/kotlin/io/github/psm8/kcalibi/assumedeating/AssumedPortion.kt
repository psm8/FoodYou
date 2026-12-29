@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.withWeight
import kotlinx.datetime.LocalDate

data class AssumedPortion(
    val batchId: BatchId,
    val food: MeasuredFoodSnapshot,
    val date: LocalDate,
    val mealId: MealId,
)

/** A batch with its use plans and skips. */
data class AssumedBatch(val batch: Batch, val usePlans: UsePlans, val skips: Skips)

/**
 * Spreads what is left in the batch over its meals and returns the portions on [days]. Those of all
 * days always add up to it.
 */
fun assumedPortions(
    assumed: AssumedBatch,
    meals: AssumedMeals,
    days: ClosedRange<LocalDate>,
): List<AssumedPortion> {
    val batch = assumed.batch
    if (batch.hasNothingLeft) return emptyList()

    val left = batch.amountLeft
    return shares(assumed.usePlans, assumed.skips, meals)
        .filter { (meal) -> meal.date in days }
        .map { (meal, share) ->
            AssumedPortion(
                batchId = batch.id,
                food =
                    batch.snapshot.copy(
                        quantity = left.withWeight(left.absoluteQuantity.forceWeight() * share)
                    ),
                date = meal.date,
                mealId = meal.meal.id,
            )
        }
}

private data class MealShare(val meal: MealOnDay, val share: Double)

/**
 * Goes through the meals in order and gives each what remains divided by the meals remaining.
 *
 * A meal that was over when a plan was changed keeps its share of the earlier plan, which is worked
 * out again here instead of being stored. The next plan spreads what is left after that.
 *
 * A skipped meal gets nothing, which leaves more for the later ones. When the last meal of a plan
 * is skipped, the next suited meal that is not gets everything.
 *
 * Meals whose portions are logged as settled days get nothing either, but still count as meals that
 * have passed. What is left in the batch is less by what they got, so the later portions stay the
 * same.
 */
private fun shares(
    usePlans: UsePlans,
    skips: Skips,
    meals: AssumedMeals,
): List<MealShare> = buildList {
    var remaining = 1.0
    usePlans.forEachIndexed { index, plan ->
        val order = meals.mealsOf(plan)
        val changedAt = usePlans.getOrNull(index + 1)?.start
        for ((mealIndex, meal) in order.meals.withIndex()) {
            if (plan.loggedBefore != null && meal.date < plan.loggedBefore) continue
            if (remaining <= 0) break
            // Before the check for the next plan: a skipped all-day meal can still go on while the
            // meal that got its food is over.
            if (Skip(meal.date, meal.meal.id) in skips) continue
            val isLeftToNextPlan = changedAt != null && !meal.isOverAt(changedAt)
            if (isLeftToNextPlan) break
            val share = remaining / (order.count - mealIndex).coerceAtLeast(1)
            remaining -= share
            add(MealShare(meal, share))
        }
    }
}
