@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.sum
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand

/**
 * What a leftover check says about one batch.
 *
 * @property eaten the diary entries that take their food from the batch.
 * @property left what is really left. Whatever is gone and not [eaten] was thrown away.
 */
data class BatchCheck(
    val batch: Batch,
    val eaten: List<FoodDiaryEntryCommand.Create>,
    val left: Weight,
)

/** Corrects the batch before food is taken, because taking all of it would close the batch. */
fun BatchCheck.toCommands(): List<BatchCommand> {
    val unit = batch.snapshot.quantity
    val eatenWeight = eaten.map { it.snapshot.quantity.absoluteQuantity.forceWeight() }.sum()
    val correction =
        BatchCommand.Correct(
            amountLeft = unit.withWeight(left + eatenWeight),
            reason = StashCorrectionReason.ThrownAway,
        )
    val takings = eaten.map {
        val taken = TakenFood(it.snapshot.quantity.amountIn(unit), it.entryTimestamp)
        BatchCommand.SetTaken(it.id, taken)
    }
    return listOf(correction) + takings
}
