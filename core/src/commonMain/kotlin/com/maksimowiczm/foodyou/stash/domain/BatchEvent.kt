package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlin.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.InstantComponentSerializer

@Serializable
sealed interface BatchEvent : DomainEvent {
    val batchId: BatchId
}

/** [snapshot] holds the food and the amount added, in the unit the user typed. */
@Serializable
data class BatchAddedEvent(
    override val batchId: BatchId,
    val stashId: StashId,
    val snapshot: MeasuredFoodSnapshot,
    @Serializable(with = InstantComponentSerializer::class) val addedAt: Instant,
) : BatchEvent

/**
 * [amount] is everything the diary entry has taken from the batch so far, not a difference. Zero
 * means it gave all of it back. [entryTimestamp] is when the entry was eaten.
 */
@Serializable
data class BatchAmountTakenEvent(
    override val batchId: BatchId,
    val diaryEntryId: FoodDiaryEntryId,
    val amount: Weight,
    @Serializable(with = InstantComponentSerializer::class) val entryTimestamp: Instant,
) : BatchEvent

/** The batch is used up and never changes again. */
@Serializable data class BatchArchivedEvent(override val batchId: BatchId) : BatchEvent
