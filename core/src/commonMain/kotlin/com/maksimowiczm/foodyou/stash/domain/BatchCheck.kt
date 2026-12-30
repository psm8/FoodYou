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
    val correction =
        BatchCommand.Correct(
            amountLeft = batch.snapshot.quantity.withWeight(leftBefore(taken)),
            reason = StashCorrectionReason.ThrownAway,
        )
    return listOf(correction) +
        allTaken(taken).map { (id, food) -> BatchCommand.SetTaken(id, food) }
}

/** What must be in the batch before food is taken, so that [BatchCheck.left] is left after it. */
internal fun BatchCheck.leftBefore(taken: Map<FoodDiaryEntryId, TakenFood>): Weight =
    left + allTaken(taken).values.map { it.amount.weightIn(batch.snapshot.quantity) }.sum()

private fun BatchCheck.allTaken(
    taken: Map<FoodDiaryEntryId, TakenFood>
): Map<FoodDiaryEntryId, TakenFood> =
    eaten.associate {
        val amount = it.snapshot.quantity.amountIn(batch.snapshot.quantity)
        it.id to TakenFood(amount, it.entryTimestamp)
    } + taken
