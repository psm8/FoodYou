package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId

sealed interface StashSourceCommand {
    data class Choose(
        val diaryEntryId: FoodDiaryEntryId,
        val source: StashSource,
        val released: Set<BatchId>,
    ) : StashSourceCommand
}
