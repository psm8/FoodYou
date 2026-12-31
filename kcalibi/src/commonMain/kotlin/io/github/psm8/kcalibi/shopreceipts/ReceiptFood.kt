@file:MustUseReturnValues

package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import io.github.psm8.kcalibi.stash.domain.BatchId
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import okio.ByteString.Companion.encodeUtf8

/**
 * @property left what taking back that it is not mine adds. Not all of the food when some was eaten
 *   and logged before, and null when all was. Also null for other outcomes.
 * @property wasInStash whether it was in the stash before it was marked as not mine. The days since
 *   the receipt can be logged or changed then, so taking it back counts from that moment.
 */
data class KnownLine(
    val barcode: Barcode,
    val outcome: LineOutcome,
    val decidedAt: Instant,
    val left: MeasuredFoodSnapshot? = null,
    val wasInStash: Boolean = false,
)

/**
 * What is known about the lines of all receipts.
 *
 * @property notMine the products that were not the user's in their last answer. One line is enough
 *   when they confirmed several at once.
 */
data class ReceiptFood(
    val lines: Map<ReceiptLineId, KnownLine> = emptyMap(),
    val notMine: Set<Barcode> = emptySet(),
) {
    /** @param notLookedUp the outcome of a line that still has to be looked up. */
    fun outcomeOf(
        receipt: StoredReceipt,
        line: ReceiptLine,
        notLookedUp: LineOutcome.NotLookedUp,
    ): LineOutcome = outcomeOrNull(receipt, line) ?: notLookedUp

    /** Whether the barcode still has to be looked up. */
    internal fun needsLookup(receipt: StoredReceipt, line: ReceiptLine): Boolean =
        outcomeOrNull(receipt, line) == null

    private fun outcomeOrNull(receipt: StoredReceipt, line: ReceiptLine): LineOutcome? =
        lines[ReceiptLineId(receipt.id, line.number)]?.outcome
            ?: when {
                !receipt.isAdded -> LineOutcome.BoughtBeforeConnecting
                line.amount <= 0 -> LineOutcome.Returned
                line.isBag -> LineOutcome.NotFood
                line.barcode == null || line.barcode.isOfShop -> LineOutcome.NoPublicBarcode
                else -> null
            }

    /** The food of receipts that was added on this [date] and is not said to be someone else's. */
    fun addedOn(date: LocalDate, timeZone: TimeZone): List<MeasuredFoodSnapshot> =
        lines.values
            .filter { it.decidedAt.toLocalDateTime(timeZone).date == date }
            .mapNotNull { (it.outcome as? LineOutcome.Added)?.food }

    /** How many receipts have lines that the user has to confirm. */
    val unconfirmedReceipts: Int
        get() =
            lines
                .filterValues { it.outcome is LineOutcome.Unconfirmed }
                .keys
                .distinctBy { it.receiptId }
                .size
}

internal sealed interface ReceiptFoodCommand {
    /** Leaves out lines that are decided already. */
    data class Decide(
        val receiptId: ReceiptId,
        val lines: List<DecidedLine>,
        val at: Instant,
    ) : ReceiptFoodCommand

    /** Leaves out lines that are not unconfirmed. */
    data class Confirm(
        val receiptId: ReceiptId,
        val lines: List<DecidedLine>,
        val at: Instant,
    ) : ReceiptFoodCommand

    data class MarkNotMine(val line: ReceiptLineId, val left: MeasuredFoodSnapshot?) :
        ReceiptFoodCommand

    data class TakeBack(val line: ReceiptLineId, val added: LineOutcome.Added?) : ReceiptFoodCommand
}

private fun ReceiptFood.decide(command: ReceiptFoodCommand): List<ReceiptFoodEvent> =
    when (command) {
        is ReceiptFoodCommand.Decide -> {
            val new = command.lines.filter { ReceiptLineId(command.receiptId, it.number) !in lines }
            if (new.isEmpty()) emptyList()
            else listOf(ReceiptLinesDecidedEvent(command.receiptId, new, command.at))
        }

        is ReceiptFoodCommand.Confirm -> {
            val unconfirmed =
                command.lines.filter {
                    val line = lines[ReceiptLineId(command.receiptId, it.number)]
                    line?.outcome is LineOutcome.Unconfirmed
                }
            if (unconfirmed.isEmpty()) emptyList()
            else listOf(ReceiptLinesConfirmedEvent(command.receiptId, unconfirmed, command.at))
        }

        is ReceiptFoodCommand.MarkNotMine ->
            if (lines[command.line]?.outcome?.foodOfUser == null) emptyList()
            else listOf(ReceiptLineNotMineEvent(command.line, command.left))

        is ReceiptFoodCommand.TakeBack ->
            if (lines[command.line]?.outcome !is LineOutcome.NotMine) emptyList()
            else listOf(ReceiptLineMineEvent(command.line, command.added))
    }

/** The food of a line that can be marked as not mine. */
private val LineOutcome.foodOfUser: MeasuredFoodSnapshot?
    get() =
        when (this) {
            is LineOutcome.Added -> food
            is LineOutcome.NothingLeft -> food
            else -> null
        }

private fun ReceiptFood.apply(event: ReceiptFoodEvent): ReceiptFood =
    when (event) {
        is ReceiptLinesDecidedEvent ->
            copy(lines = lines + event.lines.known(event.receiptId, event.decidedAt))

        is ReceiptLinesConfirmedEvent ->
            copy(
                lines = lines + event.lines.known(event.receiptId, event.confirmedAt),
                notMine =
                    // One line that is not theirs is enough, wherever the shop printed it.
                    notMine - event.lines.barcodes() +
                        event.lines.filter { it.outcome is LineOutcome.NotMine }.barcodes(),
            )

        is ReceiptLineNotMineEvent -> {
            val line = lines.getValue(event.line)
            val food = checkNotNull(line.outcome.foodOfUser)
            val notMineLine =
                line.copy(
                    outcome = LineOutcome.NotMine(food),
                    left = event.left,
                    wasInStash = true,
                )
            ReceiptFood(lines + (event.line to notMineLine), notMine + line.barcode)
        }

        is ReceiptLineMineEvent -> {
            val line = lines.getValue(event.line)
            val food = (line.outcome as LineOutcome.NotMine).food
            val outcome = event.added ?: LineOutcome.NothingLeft(food)
            val mineLine = line.copy(outcome = outcome, left = null)
            ReceiptFood(lines + (event.line to mineLine), notMine - line.barcode)
        }
    }

private fun List<DecidedLine>.barcodes() = map { it.barcode }.toSet()

private fun List<DecidedLine>.known(receiptId: ReceiptId, at: Instant) = associate {
    ReceiptLineId(receiptId, it.number) to
        KnownLine(
            it.barcode,
            it.outcome,
            at,
            left = (it.outcome as? LineOutcome.NotMine)?.food,
        )
}

internal fun Iterable<ReceiptFoodEvent>.toReceiptFood(): ReceiptFood =
    fold(ReceiptFood()) { food, event -> food.apply(event) }

internal val receiptFoodDecider =
    Decider<ReceiptFoodCommand, ReceiptFoodEvent, ReceiptFood>(
        decide = { command, food -> food.decide(command) },
        evolve = { food, event -> food.apply(event) },
        initialState = ReceiptFood(),
    )

/** The batches of the last write that added any. */
internal fun Iterable<ReceiptFoodEvent>.lastAddedBatches(): List<BatchId> = map { event ->
    when (event) {
        is ReceiptLinesDecidedEvent -> event.lines.addedBatches()
        is ReceiptLinesConfirmedEvent -> event.lines.addedBatches()
        is ReceiptLineMineEvent -> listOfNotNull(event.added?.batchId)
        is ReceiptLineNotMineEvent -> emptyList()
    }
}
    .lastOrNull { it.isNotEmpty() }
    .orEmpty()

private fun List<DecidedLine>.addedBatches() = mapNotNull {
    (it.outcome as? LineOutcome.Added)?.batchId
}

/** The same each time for the same line, so that adding it again changes nothing. */
internal fun ReceiptLineId.firstBatchId(): BatchId {
    val name = "${receiptId.shop.name}/${receiptId.number}/$number"
    val hash = name.encodeUtf8().sha256().toByteArray()
    return BatchId(Uuid.fromByteArray(hash.copyOf(Uuid.SIZE_BYTES)))
}
