package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.InstantComponentSerializer

/** Stored under a fixed name, so that the classes can be renamed and moved. See ADR-0003. */
@Serializable sealed interface BatchEvent : DomainEvent

/** [snapshot] holds the food and the amount added, in the unit the user typed. */
@Serializable
@SerialName("kcalibi.batch-added")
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
@SerialName("kcalibi.batch-amount-taken")
data class BatchAmountTakenEvent(
    val batchId: BatchId,
    val diaryEntryId: FoodDiaryEntryId,
    val amount: BatchAmount,
    @Serializable(with = InstantComponentSerializer::class) val entryTimestamp: Instant,
) : BatchEvent

/**
 * The user set what is really left. [amountLeft] is that amount and not a difference. [reason] is
 * null when the amount went up.
 */
@Serializable
@SerialName("kcalibi.batch-amount-corrected")
data class BatchAmountCorrectedEvent(
    val batchId: BatchId,
    val amountLeft: BatchAmount,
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
    UsedInDish,
}

/**
 * The food was edited, for example its package size. [snapshot] is the food and the amount added
 * after that, in the unit the user typed.
 */
@Serializable
@SerialName("kcalibi.batch-food-changed")
data class BatchFoodChangedEvent(val batchId: BatchId, val snapshot: MeasuredFoodSnapshot) :
    BatchEvent

/** The batch is used up. */
@Serializable
@SerialName("kcalibi.batch-archived")
data class BatchArchivedEvent(val batchId: BatchId) : BatchEvent

@Serializable
@SerialName("kcalibi.batch-moved")
data class BatchMovedEvent(val batchId: BatchId, val stashId: StashId) : BatchEvent

/**
 * The batch is gone with its stash or its food, used up or not. It never changes again, and what
 * diary entries took from it stays.
 */
@Serializable
@SerialName("kcalibi.batch-removed")
data class BatchRemovedEvent(val batchId: BatchId) : BatchEvent
