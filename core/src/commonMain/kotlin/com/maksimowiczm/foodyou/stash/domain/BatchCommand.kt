package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import kotlin.time.Instant

sealed interface BatchCommand {
    data class Add(
        val id: BatchId,
        val stashId: StashId,
        val snapshot: MeasuredFoodSnapshot,
        val addedAt: Instant,
    ) : BatchCommand
}
