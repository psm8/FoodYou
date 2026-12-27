@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import com.maksimowiczm.foodyou.mealplan.domain.mealAt
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import kotlinx.datetime.LocalDate

data class AssumedPortion(
    val batchId: BatchId,
    val food: MeasuredFoodSnapshot,
    val date: LocalDate,
    val mealId: MealId,
)

/** Spreads what is left in the [batch] over its meals. The portions always add up to it. */
fun assumedPortions(
    batch: Batch,
    usePlan: UsePlan,
    mealPlan: MealPlan,
): List<AssumedPortion> {
    if (batch.hasNothingLeft) return emptyList()

    return listOf(
        AssumedPortion(
            batchId = batch.id,
            food = batch.snapshot.copy(quantity = batch.amountLeft),
            date = usePlan.start.date,
            mealId = mealPlan.mealAt(usePlan.start.time).id,
        )
    )
}
