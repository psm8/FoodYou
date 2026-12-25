package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.Weight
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

    /** Sets everything the diary entry has taken from the batch to [amount]. */
    data class SetTaken(val diaryEntryId: FoodDiaryEntryId, val amount: Weight) : BatchCommand
}
