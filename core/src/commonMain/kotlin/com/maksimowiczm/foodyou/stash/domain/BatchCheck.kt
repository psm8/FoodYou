@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.sum
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId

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

/**
 * Corrects the batch before food is taken, because taking all of it would close the batch. [taken]
 * is what other new diary entries take from it, and does not count as [BatchCheck.left].
 */
fun BatchCheck.toCommands(
    taken: Map<FoodDiaryEntryId, TakenFood> = emptyMap()
): List<BatchCommand> {
    val unit = batch.snapshot.quantity
    val allTaken =
        eaten.associate {
            it.id to TakenFood(it.snapshot.quantity.amountIn(unit), it.entryTimestamp)
        } + taken
    val takenWeight = allTaken.values.map { it.amount.weightIn(unit) }.sum()
    val correction =
        BatchCommand.Correct(
            amountLeft = unit.withWeight(left + takenWeight),
            reason = StashCorrectionReason.ThrownAway,
        )
    return listOf(correction) + allTaken.map { (id, food) -> BatchCommand.SetTaken(id, food) }
}
