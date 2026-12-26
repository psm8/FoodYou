package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlin.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.InstantComponentSerializer

@Serializable sealed interface BatchEvent : DomainEvent

/** [snapshot] holds the food and the amount added, in the unit the user typed. */
@Serializable
data class BatchAddedEvent(
    val batchId: BatchId,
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
    val batchId: BatchId,
    val diaryEntryId: FoodDiaryEntryId,
    val amount: Weight,
    @Serializable(with = InstantComponentSerializer::class) val entryTimestamp: Instant,
) : BatchEvent

/**
 * The user set what is really left. [amountLeft] is that amount and not a difference, in the unit
 * the batch was added in. [reason] is null when the amount went up.
 */
@Serializable
data class BatchAmountCorrectedEvent(
    val batchId: BatchId,
    val amountLeft: FoodSnapshotQuantity,
    val reason: StashCorrectionReason?,
) : BatchEvent

/**
 * Why the amount left went down without a diary entry. With a wrong count, the food may never have
 * been there.
 */
@Serializable
enum class StashCorrectionReason {
    ThrownAway,
    WrongCount,
}

/**
 * The food was edited, for example its package size. [snapshot] is the food and the amount added
 * after that, in the unit the user typed. [resizedTaken] lists the entries that took packages or
 * servings of another size.
 */
@Serializable
data class BatchFoodChangedEvent(
    val batchId: BatchId,
    val snapshot: MeasuredFoodSnapshot,
    val resizedTaken: List<ResizedTakenFood>,
) : BatchEvent

/** Everything the diary entry took from the batch so far counts [factor] times as much. */
@Serializable data class ResizedTakenFood(val diaryEntryId: FoodDiaryEntryId, val factor: Double)

/** The batch is used up. */
@Serializable data class BatchArchivedEvent(val batchId: BatchId) : BatchEvent

@Serializable data class BatchMovedEvent(val batchId: BatchId, val stashId: StashId) : BatchEvent

/**
 * The batch is gone with its stash or its food, used up or not. It never changes again, and what
 * diary entries took from it stays.
 */
@Serializable data class BatchRemovedEvent(val batchId: BatchId) : BatchEvent
