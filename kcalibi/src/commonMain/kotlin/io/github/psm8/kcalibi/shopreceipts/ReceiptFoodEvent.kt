package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.event.DomainEvent
import io.github.psm8.kcalibi.receiptmatching.NameSuggestion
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
    val product: ShopProduct,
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
 * The user said what a product is. Its lines that wait for the user are decided right after.
 *
 * @property line the one they said it on. Null, like [matchedAt], when it was stored before matches
 *   were sent to the photo server.
 */
@Serializable
@SerialName("kcalibi.product-matched")
data class ProductMatchedEvent(
    val product: ShopProduct,
    val match: ProductMatch,
    val line: ReceiptLineId? = null,
    @Serializable(with = InstantComponentSerializer::class) val matchedAt: Instant? = null,
) : ReceiptFoodEvent {
    override fun toString() = "ProductMatchedEvent"
}

@Serializable data class SuggestedName(val product: ShopProduct, val suggestion: NameSuggestion)

/** The photo server answered what products can be. It changes nothing until the user agrees. */
@Serializable
@SerialName("kcalibi.names-suggested")
data class NamesSuggestedEvent(val names: List<SuggestedName>) : ReceiptFoodEvent {
    override fun toString() = "NamesSuggestedEvent(names=${names.size})"
}

/**
 * The user corrected the food of a line that was added, before any of it was logged.
 *
 * @property food what the batch of the line holds instead.
 */
@Serializable
@SerialName("kcalibi.receipt-line-corrected")
data class ReceiptLineCorrectedEvent(val line: ReceiptLineId, val food: MeasuredFoodSnapshot) :
    ReceiptFoodEvent {
    override fun toString() = "ReceiptLineCorrectedEvent"
}

/**
 * The user confirmed lines, which are added or not mine since, unless what the product is changed
 * meanwhile. Later lines of the products start the same way. Stored in one write with the batches
 * of those that were added.
 */
@Serializable
@SerialName("kcalibi.receipt-lines-confirmed")
data class ReceiptLinesConfirmedEvent(
    val receiptId: ReceiptId,
    val lines: List<DecidedLine>,
    @Serializable(with = InstantComponentSerializer::class) val confirmedAt: Instant,
) : ReceiptFoodEvent {
    override fun toString() = "ReceiptLinesConfirmedEvent(lines=${lines.size})"
}

/**
 * The user said that a line is not theirs, which was added or had nothing left to add. Later lines
 * of the product start the same way.
 *
 * @property left what was taken out of the stash, or null when nothing was left there.
 * @property isAmountChanged whether some was eaten or its amount was changed by hand before.
 */
@Serializable
@SerialName("kcalibi.receipt-line-not-mine")
data class ReceiptLineNotMineEvent(
    val line: ReceiptLineId,
    val left: MeasuredFoodSnapshot?,
    val isAmountChanged: Boolean = false,
) : ReceiptFoodEvent {
    override fun toString() = "ReceiptLineNotMineEvent"
}

/**
 * The user took back that a line is not theirs.
 *
 * @property added what was added, or null when nothing was left to add.
 */
@Serializable
@SerialName("kcalibi.receipt-line-mine")
data class ReceiptLineMineEvent(val line: ReceiptLineId, val added: LineOutcome.Added?) :
    ReceiptFoodEvent {
    override fun toString() = "ReceiptLineMineEvent"
}
