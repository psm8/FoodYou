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
import io.github.psm8.kcalibi.stash.domain.BatchId
import io.github.psm8.kcalibi.stash.domain.StashCorrectionReason
import io.github.psm8.kcalibi.stash.domain.withWeight
import kotlin.time.Clock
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
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

private const val FOOD_STREAM = "ShopReceiptFood"

/** Why lines wait that have a barcode to look up. */
enum class WaitingReason {
    BeingLookedUp,
    OpenFoodFactsOff,
    TriedAgainLater,
}

/**
 * Adds the food of new receipts to the first stash in the background. Only one instance may exist,
 * because it holds the lock and the running lookups.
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
                logFailure { addWaiting() }
                isLookingUp.value = false
            }
        }
    }

    fun observe(): Flow<ReceiptFood> =
        eventStore.observe<ReceiptFoodEvent>(FOOD_STREAM).map { it.toReceiptFood() }

    val waitingReason: Flow<WaitingReason> =
        combine(isLookingUp, openFoodFactsSettings.observe()) { isLookingUp, settings ->
            when {
                !settings.remoteEnabled -> WaitingReason.OpenFoodFactsOff
                isLookingUp -> WaitingReason.BeingLookedUp
                else -> WaitingReason.TriedAgainLater
            }
        }

    /** Looks up all waiting lines and adds what is found. Can be repeated. */
    fun addFood() {
        val _ = requests.trySend(Unit)
    }

    /** Takes what is left of an added line out of the stash without logging it. */
    fun markNotMine(line: ReceiptLineId) = change { food ->
        val added = food.lines[line]?.outcome as? LineOutcome.Added ?: return@change
        val batch = stashService.observeBatches().first().find { it.id == added.batchId }
        val left = batch?.let { MeasuredFoodSnapshot(it.snapshot.snapshot, it.amountLeft) }
        stashService.correctAmount(
            added.batchId,
            amountLeft = added.food.quantity.withWeight(0.grams),
            reason = StashCorrectionReason.WrongCount,
            alongside = listOf(ReceiptFoodCommand.MarkNotMine(line, left).forStream()),
        )
    }

    /** Takes back [markNotMine], also when the line only started that way. */
    fun takeBack(line: ReceiptLineId) = change { food ->
        val known = food.lines[line] ?: return@change
        val notMine = known.outcome as? LineOutcome.NotMine ?: return@change
        val boughtAt =
            loadReceipts().find { it.id == line.receiptId }?.receipt?.date ?: return@change

        val batchId = line.batchId(known.timesTakenBack + 1)
        store(
            foods = listOfNotNull(notMine.left?.let { batchId to it }),
            boughtAt = boughtAt,
            command = ReceiptFoodCommand.TakeBack(line, batchId),
        )
    }

    /** In the scope of the app, because it must not end when the user leaves the screen. */
    private fun change(block: suspend (ReceiptFood) -> Unit) {
        val _ = scope.launch { logFailure { withFood(block) } }
    }

    private suspend fun addWaiting() {
        // Also when no line waits, for the food of the last write.
        withFood {}
        val lookups = mutableMapOf<Barcode, BarcodeLookup>()
        loadReceipts()
            .filter { it.receipt != null }
            .sortedBy { it.receipt?.date }
            // One that cannot be added must not hold up the others.
            .forEach { logFailure { addWaiting(it, lookups) } }
    }

    /**
     * Everything is looked up first, so that all that can be added is stored in one write.
     *
     * @param lookups the ones of this run.
     */
    private suspend fun addWaiting(
        stored: StoredReceipt,
        lookups: MutableMap<Barcode, BarcodeLookup>,
    ) {
        val receipt = stored.receipt ?: return
        val food = observe().first()
        val waiting =
            receipt.lines.filter {
                food.outcomeOf(stored, it) == LineOutcome.Waiting
            }
        val answered = waiting.mapNotNull { line ->
            val barcode = line.barcode ?: return@mapNotNull null
            val lookup =
                lookups.getOrPut(barcode) {
                    lookUp(barcode, isOnline = BarcodeLookup.NoConnection !in lookups.values)
                }
            (lookup as? BarcodeLookup.Answered)?.let { Triple(line, barcode, it.food) }
        }
        if (answered.isEmpty()) return

        withFood { current ->
            val lines = answered.map { (line, barcode, found) ->
                val batchId = ReceiptLineId(stored.id, line.number).batchId(timesTakenBack = 0)
                val outcome = line.decide(found, barcode in current.notMine, batchId)
                DecidedLine(line.number, barcode, outcome)
            }
            store(
                foods =
                    lines.mapNotNull {
                        (it.outcome as? LineOutcome.Added)?.run { batchId to this.food }
                    },
                boughtAt = receipt.date,
                command = ReceiptFoodCommand.Decide(stored.id, lines, clock.now()),
            )
        }
    }

    private suspend fun lookUp(barcode: Barcode, isOnline: Boolean): BarcodeLookup =
        finder.findOwn(barcode)?.let(BarcodeLookup::Answered)
            ?: if (isOnline) finder.findPublic(barcode) else BarcodeLookup.NoConnection

    /** Stores the [command] and the batches in one write, as bought at this time on the clock. */
    private suspend fun store(
        foods: List<Pair<BatchId, MeasuredFoodSnapshot>>,
        boughtAt: LocalDateTime,
        command: ReceiptFoodCommand,
    ) {
        if (foods.isEmpty()) {
            handleTogether(
                listOf(command.forStream()),
                store = eventStore,
                afterStore = eventNotifier.asEventSink(),
            )
            return
        }

        val habits = assumedEatingService.observeHabits().first()
        assumedEatingService.addFoods(
            foods.map { (id, food) ->
                NewFood(id, Purchase(food, lastChoice = habits.choiceFor(food.id)), stashId = null)
            },
            // The day on the receipt, wherever the phone is.
            addedAt = boughtAt.toInstant(TimeZone.currentSystemDefault()),
            alongside = listOf(command.forStream()),
        )
        // A receipt can arrive when its day is settled already.
        assumedEatingService.logSettledDays(clock.now())
    }

    private suspend fun withFood(block: suspend (ReceiptFood) -> Unit) = changing.withLock {
        val events = eventStore.load<ReceiptFoodEvent>(FOOD_STREAM)
        if (!isStashChecked) stashService.restoreBatches(events.lastAddedBatches())
        // Again after a write that failed, because its food may be stored but missing in the stash.
        isStashChecked = false
        block(events.toReceiptFood())
        isStashChecked = true
    }

    private suspend fun loadReceipts(): List<StoredReceipt> =
        eventStore.load<ReceiptDownloadedEvent>(RECEIPTS_STREAM).map { it.read() }

    private fun ReceiptFoodCommand.forStream(): StreamCommand =
        receiptFoodDecider.forStream(FOOD_STREAM, this)

    /** The rest of the app has to keep working. What failed is still waiting or unchanged. */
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
