package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlin.time.Instant

sealed interface BatchCommand {
    data class Add(
        val id: BatchId,
        val stashId: StashId,
        val snapshot: MeasuredFoodSnapshot,
        val addedAt: Instant,
    ) : BatchCommand

    /** Sets everything the diary entry has taken from the batch to [taken]. */
    data class SetTaken(val diaryEntryId: FoodDiaryEntryId, val taken: TakenFood) : BatchCommand

    /**
     * Makes [amountLeft] what is left. [reason] is null when the amount goes up. Food that was
     * eaten is not corrected: its diary entry takes it.
     */
    data class Correct(
        val amountLeft: FoodSnapshotQuantity,
        val reason: StashCorrectionReason?,
    ) : BatchCommand
}
