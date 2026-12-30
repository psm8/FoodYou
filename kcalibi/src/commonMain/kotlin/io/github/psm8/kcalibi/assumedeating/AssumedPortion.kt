@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.negligibleWeight
import com.maksimowiczm.foodyou.stash.domain.withWeight
import kotlinx.datetime.LocalDate

data class AssumedPortion(
    val batchId: BatchId,
    val food: MeasuredFoodSnapshot,
    val date: LocalDate,
    val mealId: MealId,
)

/** A batch with its use plans and skips. */
data class AssumedBatch(val batch: Batch, val usePlans: UsePlans, val skips: Skips) {
    internal fun after(command: UsePlanCommand): AssumedBatch =
        copy(usePlans = usePlans.decide(command).fold(usePlans, UsePlans::apply))
}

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
    return spread(assumed, meals)
        .filter { it.meal.date in days }
        .map { (meal, grams) ->
            AssumedPortion(
                batchId = batch.id,
                food = batch.snapshot.copy(quantity = left.withWeight(grams.grams)),
                date = meal.date,
                mealId = meal.meal.id,
            )
        }
}

private data class MealAmount(val meal: MealOnDay, val grams: Double)

/**
 * Goes through the meals in order and gives each what remains divided by the meals remaining.
 *
 * A meal that was over when a plan was changed keeps its share of the earlier plan, which is worked
 * out again here instead of being stored. The next plan spreads what is left after that.
 *
 * A meal that was over when a dish used some of the batch keeps its share in the same way. When the
 * dish used more than the later meals had, the rest comes from the meals before it, the latest one
 * first. So logging the oldest ones never changes a later one.
 *
 * A skipped meal gets nothing, which leaves more for the later ones. When the last meal of a plan
 * is skipped, the next suited meal that is not gets everything.
 *
 * Meals whose portions are logged as settled days get nothing either, but still count as meals that
 * have passed. What is left in the batch is less by what they got, so the later portions stay the
 * same.
 */
private fun spread(assumed: AssumedBatch, meals: AssumedMeals): List<MealAmount> {
    val (_, usePlans, skips) = assumed
    val amounts = mutableListOf<MealAmount>()
    var remaining = assumed.gramsLeft + usePlans.sumOf { it.gramsUsedInDishes }

    fun useInDish(grams: Double) {
        remaining -= grams
        // Also when only a rounding error remains, or every later meal would get a part of it.
        while (remaining < negligibleWeight.grams && amounts.isNotEmpty()) {
            val latest = amounts.removeAt(amounts.lastIndex)
            val kept = remaining + latest.grams
            if (kept < negligibleWeight.grams) remaining = kept
            else {
                amounts += latest.copy(grams = kept)
                remaining = 0.0
                return
            }
        }
        remaining = remaining.coerceAtLeast(0.0)
    }

    usePlans.forEachIndexed { index, plan ->
        val order = meals.mealsOf(plan)
        val changedAt = usePlans.getOrNull(index + 1)?.start
        val usedInDishes = plan.usedInDishes.toMutableList()
        for ((mealIndex, meal) in order.meals.withIndex()) {
            if (plan.loggedBefore != null && meal.date < plan.loggedBefore) continue
            while (usedInDishes.isNotEmpty() && !meal.isOverAt(usedInDishes.first().at)) {
                useInDish(usedInDishes.removeAt(0).grams)
            }
            if (remaining <= 0) break
            // Before the check for the next plan: a skipped all-day meal can still go on while the
            // meal that got its food is over.
            if (Skip(meal.date, meal.meal.id) in skips) continue
            val isLeftToNextPlan = changedAt != null && !meal.isOverAt(changedAt)
            if (isLeftToNextPlan) break
            val share = remaining / (order.count - mealIndex).coerceAtLeast(1)
            remaining -= share
            amounts += MealAmount(meal, share)
        }
        usedInDishes.forEach { useInDish(it.grams) }
    }
    return amounts
}

private val UsePlan.gramsUsedInDishes: Double
    get() = usedInDishes.sumOf { it.grams }
