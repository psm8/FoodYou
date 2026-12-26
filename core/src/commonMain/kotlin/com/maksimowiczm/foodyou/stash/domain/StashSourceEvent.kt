package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlinx.serialization.Serializable

@Serializable sealed interface StashSourceEvent : DomainEvent

/**
 * The user chose where the whole diary entry takes its food from. [releasedBatchIds] are all the
 * batches the entry had used before and does not follow any more. An entry without this event takes
 * its food automatically.
 *
 * [StashSource.NotFromStash] is also stored when the stash or batch the user picked cannot feed the
 * entry on its day.
 */
@Serializable
data class StashSourceChosenEvent(
    val diaryEntryId: FoodDiaryEntryId,
    val source: StashSource,
    val releasedBatchIds: Set<BatchId>,
) : StashSourceEvent
