package io.github.psm8.kcalibi.shopreceipts

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.StreamCommand
import com.maksimowiczm.foodyou.common.event.asEventSink
import com.maksimowiczm.foodyou.common.event.forStream
import com.maksimowiczm.foodyou.common.event.handleTogether
import com.maksimowiczm.foodyou.common.load
import com.maksimowiczm.foodyou.common.observe
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSettingsRepository
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.NewFood
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.stash.application.StashService
import io.github.psm8.kcalibi.stash.domain.Batch
import io.github.psm8.kcalibi.stash.domain.BatchId
import io.github.psm8.kcalibi.stash.domain.StashCorrectionReason
import io.github.psm8.kcalibi.stash.domain.changedTo
import io.github.psm8.kcalibi.stash.domain.withWeight
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val FOOD_STREAM = "ShopReceiptFood"

/** @property food null when no database has the barcode. */
private class FoundLine(val line: ReceiptLine, val barcode: Barcode, val food: FoundFood?)

/**
 * Adds the food of new and of chosen receipts to the first stash in the background, or asks the
 * user about each line before, when the receipt needs it. Only one instance may exist, because it
 * holds the lock and the running lookups.
 */
class ReceiptFoodService
internal constructor(
    private val finder: BarcodeFoodFinder,
    private val openFoodFactsSettings: OpenFoodFactsSettingsRepository,
    private val assumedEatingService: AssumedEatingService,
    private val stashService: StashService,
    private val eventStore: EventStore,
    private val eventNotifier: EventNotifier,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val logger: Logger,
) {
    /** Several requests during a run lead to one more. */
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val isLookingUp = MutableStateFlow(false)

    // What a line becomes depends on what the user said about the ones before.
    private val changing = Mutex()

    private var isStashChecked = false

    init {
        val _ = scope.launch {
            for (request in requests) {
                isLookingUp.value = true
                logFailure { lookUpAll() }
                isLookingUp.value = false
            }
        }
    }

    fun observe(): Flow<ReceiptFood> =
        eventStore.observe<ReceiptFoodEvent>(FOOD_STREAM).map { it.toReceiptFood() }

    /** The outcome of all lines that still have to be looked up. */
    val notLookedUp: Flow<LineOutcome.NotLookedUp> =
        combine(isLookingUp, openFoodFactsSettings.observe()) { isLookingUp, settings ->
            when {
                !settings.remoteEnabled -> LineOutcome.NotLookedUp.OpenFoodFactsOff
                isLookingUp -> LineOutcome.NotLookedUp.BeingLookedUp
                else -> LineOutcome.NotLookedUp.TriedAgainLater
            }
        }

    /** Looks up all lines that are not looked up and adds what is found. Can be repeated. */
    fun addFood() {
        val _ = requests.trySend(Unit)
    }

    /**
     * Takes what is left of an added line out of the stash without logging it. Also works for a
     * line with nothing left, because later lines of the product start the same way.
     */
    fun markNotMine(line: ReceiptLineId) = change { food ->
        when (val outcome = food.lines[line]?.outcome) {
            is LineOutcome.Added ->
                stashService.correctAmount(
                    outcome.batchId,
                    amountLeft = outcome.food.quantity.withWeight(0.grams),
                    reason = StashCorrectionReason.WrongCount,
                    alongside = { batch -> listOf(notMineCommand(line, batch).forStream()) },
                )
            is LineOutcome.NothingLeft -> store(notMineCommand(line, batch = null))
            else -> Unit
        }
    }

    /**
     * Adds the lines of a receipt that waited for the user, or marks them as not mine, all in one
     * write.
     *
     * @param isMine by the number of the line. Lines that are not in it keep waiting.
     */
    fun confirm(receiptId: ReceiptId, isMine: Map<Int, Boolean>) = change { food ->
        val stored = loadReceipts().find { it.id == receiptId }
        val receipt = stored?.receipt ?: return@change

        val lines = isMine.mapNotNull { (number, isTicked) ->
            val id = ReceiptLineId(receiptId, number)
            val known = food.lines[id] ?: return@mapNotNull null
            val waiting = known.outcome as? LineOutcome.Unconfirmed ?: return@mapNotNull null
            val bought = waiting.food.asItIsNow(known.barcode)
            val outcome =
                if (isTicked) LineOutcome.Added(id.firstBatchId(), bought)
                else LineOutcome.NotMine(bought)
            DecidedLine(number, known.barcode, outcome)
        }
        val now = clock.now()
        store(
            foods = lines.mapNotNull { it.outcome as? LineOutcome.Added },
            addedAt = stored.countsFrom(receipt, answeredAt = now),
            command = ReceiptFoodCommand.Confirm(receiptId, lines, now),
        )
    }

    private fun notMineCommand(line: ReceiptLineId, batch: Batch?) =
        ReceiptFoodCommand.MarkNotMine(
            line,
            left =
                batch
                    ?.takeUnless { it.hasNothingLeft }
                    ?.let { it.snapshot.copy(quantity = it.amountLeft) },
        )

    /** Takes back [markNotMine], also when the line only started that way. */
    fun takeBack(line: ReceiptLineId) = change { food ->
        val known = food.lines[line] ?: return@change
        if (known.outcome !is LineOutcome.NotMine) return@change
        val stored = loadReceipts().find { it.id == line.receiptId }
        val receipt = stored?.receipt ?: return@change

        val added = known.left?.let { LineOutcome.Added(BatchId(), it.asItIsNow(known.barcode)) }
        store(
            foods = listOfNotNull(added),
            addedAt =
                if (known.wasInStash) clock.now()
                else stored.countsFrom(receipt, answeredAt = known.decidedAt),
            command = ReceiptFoodCommand.TakeBack(line, added),
        )
    }

    /** As the own product with the [barcode], which can be new or corrected, if it has calories. */
    private suspend fun MeasuredFoodSnapshot.asItIsNow(barcode: Barcode) =
        finder
            .findOwn(barcode)
            ?.takeIf { it.food.nutritionFacts.energy.value != null }
            ?.let { changedTo(it.food, it.servingQuantity, it.packageQuantity) } ?: this

    /** In the scope of the app, because it must not end when the user leaves the screen. */
    private fun change(block: suspend (ReceiptFood) -> Unit) {
        val _ = scope.launch { logFailure { withFood(block) } }
    }

    private suspend fun lookUpAll() {
        val food = changing.withLock { loadFoodAndRepairStash() }
        val lookups = mutableMapOf<Barcode, BarcodeLookup>()
        loadReceipts()
            // One that cannot be added must not hold up the others.
            .forEach { logFailure { lookUp(it, food, lookups) } }
    }

    /**
     * Everything is looked up first, so that all that can be added is stored in one write.
     *
     * @param lookups the ones of this run.
     */
    private suspend fun lookUp(
        stored: StoredReceipt,
        food: ReceiptFood,
        lookups: MutableMap<Barcode, BarcodeLookup>,
    ) {
        val receipt = stored.receipt ?: return
        val found =
            receipt.lines
                .filter { food.needsLookup(stored, it) }
                .mapNotNull { line ->
                    val barcode = line.barcode ?: return@mapNotNull null
                    val lookup =
                        lookups.getOrPut(barcode) {
                            find(barcode, isOnline = BarcodeLookup.NoConnection !in lookups.values)
                        }
                    (lookup as? BarcodeLookup.Answered)?.let { FoundLine(line, barcode, it.food) }
                }
        if (found.isEmpty()) return

        withFood { current ->
            val now = clock.now()
            // Not from the history above, because the user can say what is not theirs meanwhile.
            val lines = found.map {
                val batchId = ReceiptLineId(stored.id, it.line.number).firstBatchId()
                val outcome = it.line.decide(it.food, it.barcode in current.notMine, batchId)
                DecidedLine(
                    it.line.number,
                    it.barcode,
                    if (stored.needsConfirmation) outcome.untilConfirmed() else outcome,
                )
            }
            store(
                foods = lines.mapNotNull { it.outcome as? LineOutcome.Added },
                addedAt = stored.countsFrom(receipt, answeredAt = now),
                command = ReceiptFoodCommand.Decide(stored.id, lines, now),
            )
        }
    }

    private suspend fun find(barcode: Barcode, isOnline: Boolean): BarcodeLookup =
        finder.findOwn(barcode)?.let(BarcodeLookup::Answered)
            ?: if (isOnline) finder.findPublic(barcode) else BarcodeLookup.NoConnection

    private suspend fun store(command: ReceiptFoodCommand) =
        handleTogether(
            listOf(command.forStream()),
            store = eventStore,
            afterStore = eventNotifier.asEventSink(),
        )

    /** Stores the [command] and the batches in one write. */
    private suspend fun store(
        foods: List<LineOutcome.Added>,
        addedAt: Instant,
        command: ReceiptFoodCommand,
    ) {
        if (foods.isEmpty()) return store(command)

        val habits = assumedEatingService.observeHabits().first()
        assumedEatingService.addFoods(
            foods.map { (id, food) ->
                NewFood(id, Purchase(food, lastChoice = habits.choiceFor(food.id)), stashId = null)
            },
            addedAt,
            alongside = listOf(command.forStream()),
        )
        // A receipt can arrive when its day is settled already.
        assumedEatingService.logSettledDays(clock.now())
    }

    private suspend fun withFood(block: suspend (ReceiptFood) -> Unit) = changing.withLock {
        val food = loadFoodAndRepairStash()
        // Again after a write that failed, because its food may be stored but missing in the stash.
        isStashChecked = false
        block(food)
        isStashChecked = true
    }

    /** Only the food of the last write can be missing in the stash. */
    private suspend fun loadFoodAndRepairStash(): ReceiptFood {
        val events = eventStore.load<ReceiptFoodEvent>(FOOD_STREAM)
        if (!isStashChecked) stashService.restoreBatches(events.lastAddedBatches())
        isStashChecked = true
        return events.toReceiptFood()
    }

    private suspend fun loadReceipts(): List<StoredReceipt> =
        eventStore.load<ReceiptEvent>(RECEIPTS_STREAM).toStoredReceipts()

    private fun ReceiptFoodCommand.forStream(): StreamCommand =
        receiptFoodDecider.forStream(FOOD_STREAM, this)

    /** The rest of the app has to keep working. What failed is tried again later or unchanged. */
    private suspend fun logFailure(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Only the type, because the message could hold what the user bought.
            logger.e { "Could not change the food of receipts: ${e::class.simpleName}" }
        }
    }
}
