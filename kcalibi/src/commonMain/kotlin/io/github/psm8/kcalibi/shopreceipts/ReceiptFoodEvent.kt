package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.event.DomainEvent
import io.github.psm8.kcalibi.stash.domain.BatchId
import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.InstantComponentSerializer

/** @property number the [ReceiptLine.number]. */
@Serializable data class ReceiptLineId(val receiptId: ReceiptId, val number: Int)

/**
 * What became of the lines of receipts. Stored under fixed names, so that the classes can be
 * renamed and moved. See ADR-0003.
 *
 * Debug builds log every event, and what the user bought is personal, so their texts leave it out.
 */
@Serializable sealed interface ReceiptFoodEvent : DomainEvent

@Serializable
data class DecidedLine(
    val number: Int,
    val barcode: Barcode,
    val outcome: LineOutcome.Decided,
)

/** Stored in one write with the batches of the lines that were added. */
@Serializable
@SerialName("kcalibi.receipt-lines-decided")
data class ReceiptLinesDecidedEvent(
    val receiptId: ReceiptId,
    val lines: List<DecidedLine>,
    @Serializable(with = InstantComponentSerializer::class) val decidedAt: Instant,
) : ReceiptFoodEvent {
    override fun toString() = "ReceiptLinesDecidedEvent(lines=${lines.size})"
}

/**
 * The user said that an added line is not theirs. Later lines of the product start the same way.
 *
 * @property left what was taken out of the stash, or null when nothing was left there.
 * @property isPartGone whether some of the batch was eaten, logged or thrown away before.
 */
@Serializable
@SerialName("kcalibi.receipt-line-not-mine")
data class ReceiptLineNotMineEvent(
    val line: ReceiptLineId,
    val left: MeasuredFoodSnapshot?,
    val isPartGone: Boolean,
) : ReceiptFoodEvent {
    override fun toString() = "ReceiptLineNotMineEvent"
}

/**
 * The user took back that a line is not theirs.
 *
 * @property batchId the new batch. There is none when nothing was left to add.
 */
@Serializable
@SerialName("kcalibi.receipt-line-mine")
data class ReceiptLineMineEvent(val line: ReceiptLineId, val batchId: BatchId) : ReceiptFoodEvent {
    override fun toString() = "ReceiptLineMineEvent"
}
