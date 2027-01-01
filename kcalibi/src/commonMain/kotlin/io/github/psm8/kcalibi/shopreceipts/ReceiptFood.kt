@file:MustUseReturnValues

package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import io.github.psm8.kcalibi.receiptmatching.NameSuggestion
import io.github.psm8.kcalibi.receiptmatching.SentLine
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
 * @property isAmountChanged whether some was eaten or its amount was changed by hand before it was
 *   marked as not mine. Then taking it back does not add what was bought.
 */
data class KnownLine(
    val product: ShopProduct,
    val outcome: LineOutcome,
    val decidedAt: Instant,
    val left: MeasuredFoodSnapshot? = null,
    val wasInStash: Boolean = false,
    val isAmountChanged: Boolean = false,
)

/**
 * What is known about the lines of all receipts.
 *
 * @property notMine the products that were not the user's in their last answer. One line is enough
 *   when they confirmed several at once.
 * @property matches what the user said that products are, or only what size the food has that a
 *   barcode found. Other matches made by a barcode are not kept, because an own product can take
 *   their place at any time.
 * @property suggestions what the photo server answered when it was asked about products.
 */
data class ReceiptFood(
    val lines: Map<ReceiptLineId, KnownLine> = emptyMap(),
    val notMine: Set<ShopProduct> = emptySet(),
    val matches: Map<ShopProduct, ProductMatch> = emptyMap(),
    val suggestions: Map<ShopProduct, NameSuggestion> = emptyMap(),
) {
    /** @param notLookedUp the outcome of a line that still has to be looked up. */
    fun outcomeOf(
        receipt: StoredReceipt,
        line: ReceiptLine,
        notLookedUp: LineOutcome.NotLookedUp,
    ): LineOutcome = outcomeOrNull(receipt, line) ?: notLookedUp

    /**
     * Whether the barcode has to be looked up when the product has no match: it was not yet, or the
     * line waits with an own product that is not its match any more.
     */
    internal fun needsLookup(receipt: StoredReceipt, line: ReceiptLine): Boolean =
        when (val outcome = outcomeOrNull(receipt, line)) {
            null -> true
            is LineOutcome.NoCalories -> outcome.found.isOwn
            is LineOutcome.NoPackSize -> outcome.found.isOwn
            is LineOutcome.Unconfirmed -> outcome.food.snapshot.isOwn
            else -> false
        }

    /** Whether a product match still decides what becomes of the line. */
    internal fun isOpen(receipt: StoredReceipt, line: ReceiptLine): Boolean =
        outcomeOrNull(receipt, line).isOpen

    /** How many lines wait for the user to say what they are. */
    fun unmatchedIn(receipt: StoredReceipt): Int =
        receipt.receipt?.lines.orEmpty().count {
            outcomeOrNull(receipt, it) is LineOutcome.Unmatched
        }

    /** The food that was found for the line, with the sizes it was found or matched with. */
    fun foodOf(receipt: StoredReceipt, line: ReceiptLine): ProductMatch.Food? {
        val known = lines[ReceiptLineId(receipt.id, line.number)] ?: return null
        return when (val outcome = known.outcome) {
            is LineOutcome.NoCalories -> outcome.found
            is LineOutcome.NoPackSize -> outcome.found
            else -> {
                val (food, quantity) = outcome.foodOfUser ?: return null
                (matches[known.product] as? ProductMatch.Food)?.takeIf { it.food.id == food.id }
                    ?: ProductMatch.Food(food, quantity.servingQuantity, quantity.packageQuantity)
            }
        }
    }

    /** What the photo server thinks the line is, as long as the user has to say it. */
    fun suggestionFor(receipt: StoredReceipt, line: ReceiptLine): NameSuggestion? =
        if (isNameUnknown(receipt, line)) suggestions[line.productIn(receipt.id.shop)] else null

    /** The products of a receipt that the photo server was not asked about yet. */
    internal fun unaskedIn(stored: StoredReceipt): List<Pair<ShopProduct, SentLine>> {
        val receipt = stored.receipt ?: return emptyList()
        val shop = stored.id.shop
        return receipt.lines
            .filter { isNameUnknown(stored, it) && it.productIn(shop) !in suggestions }
            .mapNotNull { line ->
                line.toSentLine(shop, receipt.date.date)?.let { line.productIn(shop) to it }
            }
    }

    /** Not when only the size of a pack is missing, because the barcode has said what it is. */
    private fun isNameUnknown(receipt: StoredReceipt, line: ReceiptLine): Boolean =
        outcomeOrNull(receipt, line).let {
            it is LineOutcome.Unmatched && it !is LineOutcome.NoPackSize
        }

    private fun outcomeOrNull(receipt: StoredReceipt, line: ReceiptLine): LineOutcome? =
        lines[ReceiptLineId(receipt.id, line.number)]?.outcome
            ?: when {
                !receipt.isAdded -> LineOutcome.BoughtBeforeConnecting
                line.amount <= 0 -> LineOutcome.Returned
                line.isBag -> LineOutcome.Bag
                line.publicBarcode == null -> LineOutcome.NoPublicBarcode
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
    /** Leaves out lines that are decided already, except those that wait for the user. */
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

    data class Match(
        val product: ShopProduct,
        val match: ProductMatch,
        val line: ReceiptLineId,
        val at: Instant,
    ) : ReceiptFoodCommand

    data class Suggest(val names: List<SuggestedName>) : ReceiptFoodCommand

    data class Correct(val line: ReceiptLineId, val food: MeasuredFoodSnapshot) : ReceiptFoodCommand

    data class MarkNotMine(
        val line: ReceiptLineId,
        val left: MeasuredFoodSnapshot?,
        val isAmountChanged: Boolean = false,
    ) : ReceiptFoodCommand

    data class TakeBack(val line: ReceiptLineId, val added: LineOutcome.Added?) : ReceiptFoodCommand
}

private fun ReceiptFood.decide(command: ReceiptFoodCommand): List<ReceiptFoodEvent> =
    when (command) {
        is ReceiptFoodCommand.Decide -> {
            val open =
                command.lines.filter {
                    val outcome = lines[ReceiptLineId(command.receiptId, it.number)]?.outcome
                    outcome.isOpen && outcome != it.outcome
                }
            if (open.isEmpty()) emptyList()
            else listOf(ReceiptLinesDecidedEvent(command.receiptId, open, command.at))
        }

        is ReceiptFoodCommand.Match ->
            if (matches[command.product] == command.match) emptyList()
            else
                listOf(
                    ProductMatchedEvent(command.product, command.match, command.line, command.at)
                )

        is ReceiptFoodCommand.Suggest -> listOf(NamesSuggestedEvent(command.names))

        is ReceiptFoodCommand.Correct -> {
            val outcome = lines[command.line]?.outcome
            if (outcome !is LineOutcome.Added || outcome.food == command.food) emptyList()
            else listOf(ReceiptLineCorrectedEvent(command.line, command.food))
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
            else
                listOf(ReceiptLineNotMineEvent(command.line, command.left, command.isAmountChanged))

        is ReceiptFoodCommand.TakeBack ->
            if (lines[command.line]?.outcome !is LineOutcome.NotMine) emptyList()
            else listOf(ReceiptLineMineEvent(command.line, command.added))
    }

/** Whether nothing was added or refused yet, so that the line follows what its product is. */
private val LineOutcome?.isOpen: Boolean
    get() = this == null || this is LineOutcome.Unmatched || this is LineOutcome.Unconfirmed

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
                    notMine - event.lines.products() +
                        event.lines.filter { it.outcome is LineOutcome.NotMine }.products(),
            )

        is ProductMatchedEvent -> copy(matches = matches + (event.product to event.match))

        is NamesSuggestedEvent ->
            copy(suggestions = suggestions + event.names.associate { it.product to it.suggestion })

        is ReceiptLineCorrectedEvent -> {
            val line = lines.getValue(event.line)
            val corrected = (line.outcome as LineOutcome.Added).copy(food = event.food)
            copy(lines = lines + (event.line to line.copy(outcome = corrected)))
        }

        is ReceiptLineNotMineEvent -> {
            val line = lines.getValue(event.line)
            val food = checkNotNull(line.outcome.foodOfUser)
            val notMineLine =
                line.copy(
                    outcome = LineOutcome.NotMine(food),
                    left = event.left,
                    wasInStash = true,
                    // What was taken back before can be less than was bought.
                    isAmountChanged = line.isAmountChanged || event.isAmountChanged,
                )
            copy(lines + (event.line to notMineLine), notMine + line.product)
        }

        is ReceiptLineMineEvent -> {
            val line = lines.getValue(event.line)
            val food = (line.outcome as LineOutcome.NotMine).food
            val outcome = event.added ?: LineOutcome.NothingLeft(food)
            val mineLine = line.copy(outcome = outcome, left = null)
            copy(lines + (event.line to mineLine), notMine - line.product)
        }
    }

private fun List<DecidedLine>.products() = map { it.product }.toSet()

private fun List<DecidedLine>.known(receiptId: ReceiptId, at: Instant) = associate {
    ReceiptLineId(receiptId, it.number) to
        KnownLine(
            it.product,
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

/** The batches that the last write added. */
internal fun Iterable<ReceiptFoodEvent>.lastAddedBatches(): List<BatchId> =
    when (val event = lastOrNull()) {
        is ReceiptLinesDecidedEvent -> event.lines.addedBatches()
        is ReceiptLinesConfirmedEvent -> event.lines.addedBatches()
        is ReceiptLineMineEvent -> listOfNotNull(event.added?.batchId)
        is ProductMatchedEvent,
        is NamesSuggestedEvent,
        is ReceiptLineCorrectedEvent,
        is ReceiptLineNotMineEvent,
        null -> emptyList()
    }

private fun List<DecidedLine>.addedBatches() = mapNotNull {
    (it.outcome as? LineOutcome.Added)?.batchId
}

/** The same each time for the same line, so that adding it again changes nothing. */
internal fun ReceiptLineId.firstBatchId(): BatchId {
    val name = "${receiptId.shop.name}/${receiptId.number}/$number"
    val hash = name.encodeUtf8().sha256().toByteArray()
    return BatchId(Uuid.fromByteArray(hash.copyOf(Uuid.SIZE_BYTES)))
}
