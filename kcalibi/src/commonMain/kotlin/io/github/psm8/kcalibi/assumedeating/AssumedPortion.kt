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

/**
 * Spreads what is left in the [batch] over its meals and returns the portions on [days]. Those of
 * all days always add up to it.
 */
fun assumedPortions(
    batch: Batch,
    usePlans: UsePlans,
    meals: AssumedMeals,
    days: ClosedRange<LocalDate>,
): List<AssumedPortion> {
    if (batch.hasNothingLeft) return emptyList()

    val left = batch.amountLeft
    return shares(usePlans, meals)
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
 */
private fun shares(usePlans: UsePlans, meals: AssumedMeals): List<MealShare> = buildList {
    var remaining = 1.0
    usePlans.forEachIndexed { index, plan ->
        val planned = meals.mealsOf(plan, isDayOfPurchase = index == 0)
        val changedAt = usePlans.getOrNull(index + 1)?.start
        val counted =
            if (changedAt == null) planned
            else
                planned.takeWhile {
                    it.date < changedAt.date ||
                        it.date == changedAt.date && it.meal.isOverAt(changedAt.time)
                }
        counted.forEachIndexed { mealIndex, meal ->
            val share = remaining / (planned.size - mealIndex)
            remaining -= share
            if (share > 0) add(MealShare(meal, share))
        }
    }
}
