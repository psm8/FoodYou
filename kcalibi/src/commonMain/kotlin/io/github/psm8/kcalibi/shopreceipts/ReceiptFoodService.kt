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
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val FOOD_STREAM = "ShopReceiptFood"

/** The photo server takes no more at once. */
private const val MAX_SUGGESTED_LINES = 50

/** @property public what the public databases said, null when they were not asked. */
private class FoundLine(
    val line: ReceiptLine,
    val product: ShopProduct,
    val public: BarcodeLookup.Answered? = null,
)

/**
 * Adds the food of new and of chosen receipts to the first stash in the background, or asks the
 * user about each line before, when the receipt needs it. Only one instance may exist, because it
 * holds the lock and the running lookups.
 */
class ReceiptFoodService
internal constructor(
    private val finder: BarcodeFoodFinder,
    private val openFoodFactsSettings: OpenFoodFactsSettingsRepository,
    private val nameSuggester: NameSuggester,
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
    private val suggestionRequests = Channel<Unit>(Channel.CONFLATED)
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
                // Only now it is known which lines no barcode can match.
                val _ = suggestionRequests.trySend(Unit)
            }
        }
        // Apart from the lookups, because the photo server can take half a minute to answer.
        val _ = scope.launch {
            for (request in suggestionRequests) logFailure { suggestNames() }
        }
    }

    fun observe(): Flow<ReceiptFood> =
        eventStore.observe<ReceiptFoodEvent>(FOOD_STREAM).map { it.toReceiptFood() }

    /** How many lines wait for the user to say what they are. */
    val unmatchedLines: Flow<Int> =
        combine(
                eventStore.observe<ReceiptEvent>(RECEIPTS_STREAM).map { it.toStoredReceipts() },
                observe(),
            ) { receipts, food ->
                receipts.sumOf(food::unmatchedIn)
            }
            .distinctUntilChanged()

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
     * Says what the product of the [line] is. All its lines that wait for the user are decided at
     * once, each from the day its receipt counts, and so are later ones. Food already added stays
     * as it is.
     */
    fun match(line: ReceiptLineId, match: ProductMatch) = inBackground {
        val (receipt, matched) = loadReceipts().findLine(line) ?: return@inBackground
        val product = matched.productIn(receipt.id.shop)
        withFood { store(ReceiptFoodCommand.Match(product, match, line, clock.now())) }
        decideOpenLinesOf(product)
        // The matched food can have been deleted, and then the barcode decides again.
        addFood()
    }

    /**
     * Like [match] with an own product that corrects the food of the [line]. Its food in the stash
     * is corrected too, as long as nothing of it is logged and the calories are known.
     */
    fun correct(line: ReceiptLineId, id: UserProductId) = inBackground {
        val (receipt, corrected) = loadReceipts().findLine(line) ?: return@inBackground
        val own = finder.findOwn(id) ?: return@inBackground
        val product = corrected.productIn(receipt.id.shop)
        withFood { food ->
            val match = ReceiptFoodCommand.Match(product, own, line, clock.now())
            val known = food.lines[line]
            val added = known?.outcome as? LineOutcome.Added
            if (added == null || own.food.nutritionFacts.energy.value == null)
                return@withFood store(match)

            val correctedFood = corrected.foodInsteadOf(added.food, own, known.isAmountChanged)
            stashService.replaceFood(added.batchId, correctedFood) { isReplaced ->
                val correction = ReceiptFoodCommand.Correct(line, correctedFood)
                val commands = listOfNotNull(match, correction.takeIf { isReplaced })
                listOf(receiptFoodDecider.forStream(FOOD_STREAM, commands))
            }
        }
        decideOpenLinesOf(product)
    }

    /** What is not done when the app is killed in between is done by [addFood]. */
    private suspend fun decideOpenLinesOf(product: ShopProduct) {
        val food = changing.withLock { loadFoodAndRepairStash() }
        loadReceipts().forEach { stored ->
            val found =
                stored
                    .openLines(food)
                    .filter { it.productIn(stored.id.shop) == product }
                    .map { FoundLine(it, product) }
            decide(stored, found)
        }
    }

    private fun StoredReceipt.openLines(food: ReceiptFood): List<ReceiptLine> =
        receipt?.lines.orEmpty().filter { food.isOpen(this, it) }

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
     * Adds the unconfirmed lines of a receipt, or marks them as not mine, all in one write.
     *
     * @param isMine by the number of the line. Lines that are not in it stay unconfirmed.
     */
    fun confirm(receiptId: ReceiptId, isMine: Map<Int, Boolean>) = change { food ->
        val stored = loadReceipts().find { it.id == receiptId }
        val receipt = stored?.receipt ?: return@change

        val lines = isMine.mapNotNull { (number, isTicked) ->
            val id = ReceiptLineId(receiptId, number)
            val known = food.lines[id] ?: return@mapNotNull null
            val unconfirmed = known.outcome as? LineOutcome.Unconfirmed ?: return@mapNotNull null
            val line = receipt.lines.find { it.number == number } ?: return@mapNotNull null
            val match = food.matchOf(known.product)
            val outcome =
                when {
                    !isTicked -> LineOutcome.NotMine(unconfirmed.food)
                    match != null ->
                        line.decide(
                            match,
                            isNotMine = false,
                            needsConfirmation = false,
                            id.firstBatchId(),
                        )
                    else -> LineOutcome.Added(id.firstBatchId(), unconfirmed.food)
                }
            DecidedLine(number, known.product, outcome)
        }
        store(
            foods = lines.mapNotNull { it.outcome as? LineOutcome.Added },
            addedAt = stored.countsFrom(receipt),
            command = ReceiptFoodCommand.Confirm(receiptId, lines, clock.now()),
        )
    }

    private fun notMineCommand(line: ReceiptLineId, batch: Batch?) =
        ReceiptFoodCommand.MarkNotMine(
            line,
            left =
                batch
                    ?.takeUnless { it.hasNothingLeft }
                    ?.let { it.snapshot.copy(quantity = it.amountLeft) },
            isAmountChanged = batch != null && (batch.isLogged || batch.isAmountCorrected),
        )

    /** Takes back [markNotMine], also when the line only started that way. */
    fun takeBack(line: ReceiptLineId) = change { food ->
        val known = food.lines[line] ?: return@change
        if (known.outcome !is LineOutcome.NotMine) return@change
        val (stored, takenBack) = loadReceipts().findLine(line) ?: return@change
        val receipt = stored.receipt ?: return@change

        // Without calories it would count as nothing.
        val match =
            (food.matchOf(known.product) as? ProductMatch.Food)?.takeIf {
                it.food.nutritionFacts.energy.value != null
            }
        val added =
            known.left?.let { left ->
                val foodNow = match?.let {
                    takenBack.foodInsteadOf(left, it, known.isAmountChanged)
                }
                LineOutcome.Added(BatchId(), foodNow ?: left)
            }
        store(
            foods = listOfNotNull(added),
            addedAt = if (known.wasInStash) clock.now() else stored.countsFrom(receipt),
            command = ReceiptFoodCommand.TakeBack(line, added),
        )
    }

    /**
     * What a new line of the [product] gets now, or null when only its barcode can say it. A
     * changed food of the user is used as it is now, and a deleted one no longer.
     */
    private suspend fun ReceiptFood.matchOf(product: ShopProduct): ProductMatch? {
        val own = (product as? ShopProduct.Public)?.let { finder.findOwn(it.barcode) }
        val match = matches[product]
        if (match !is ProductMatch.Food) return match ?: own
        return when {
            match.isByBarcode && own != null && own.food.id != match.food.id -> own
            !match.isOwn -> match
            else ->
                finder
                    .findOwn(match.food.id)
                    ?.copy(pieceQuantity = match.pieceQuantity, isByBarcode = match.isByBarcode)
                    ?: own
        }
    }

    /** The food of a line whose product has this [match] now, instead of the [current] food. */
    private fun ReceiptLine.foodInsteadOf(
        current: MeasuredFoodSnapshot,
        match: ProductMatch.Food,
        isAmountChanged: Boolean,
    ): MeasuredFoodSnapshot {
        val bought = if (isAmountChanged) null else foodOf(match)
        return bought ?: current.changedTo(match.food, match.servingQuantity, match.packageQuantity)
    }

    /** In the scope of the app, because it must not end when the user leaves the screen. */
    private fun inBackground(block: suspend () -> Unit) {
        val _ = scope.launch { logFailure(block) }
    }

    private fun change(block: suspend (ReceiptFood) -> Unit) = inBackground { withFood(block) }

    private suspend fun lookUpAll() {
        val food = changing.withLock { loadFoodAndRepairStash() }
        val lookups = mutableMapOf<Barcode, BarcodeLookup>()
        loadReceipts()
            // One that cannot be added must not hold up the others.
            .forEach { logFailure { lookUp(it, food, lookups) } }
    }

    /**
     * Everything is looked up first, so that all that can be added is stored in one write. A line
     * that waits for the user is looked up only among their own products.
     *
     * @param lookups the ones of this run.
     */
    private suspend fun lookUp(
        stored: StoredReceipt,
        food: ReceiptFood,
        lookups: MutableMap<Barcode, BarcodeLookup>,
    ) {
        val found =
            stored.openLines(food).mapNotNull { line ->
                val product = line.productIn(stored.id.shop)
                val barcode = line.publicBarcode
                when {
                    food.matchOf(product) != null -> FoundLine(line, product)
                    !food.needsLookup(stored, line) -> null
                    barcode == null -> FoundLine(line, product, BarcodeLookup.Answered(null))
                    else -> {
                        val lookup =
                            lookups.getOrPut(barcode) {
                                if (BarcodeLookup.NoConnection in lookups.values)
                                    BarcodeLookup.NoConnection
                                else finder.findPublic(barcode)
                            }
                        (lookup as? BarcodeLookup.Answered)?.let {
                            FoundLine(line, product, it)
                        }
                    }
                }
            }
        decide(stored, found)
    }

    /** Asks about each product once, those bought last first. A failure is asked again later. */
    private suspend fun suggestNames() {
        val food = observe().first()
        val unasked =
            loadReceipts()
                .sortedByDescending { it.receipt?.date }
                .flatMap(food::unaskedIn)
                .distinctBy { (product, _) -> product }
        unasked.chunked(MAX_SUGGESTED_LINES).forEach { asked ->
            val suggestions = nameSuggester.suggest(asked.map { it.second }) ?: return
            val names = asked.zip(suggestions) { (product, _), it -> SuggestedName(product, it) }
            withFood { store(ReceiptFoodCommand.Suggest(names)) }
        }
    }

    /** Stores what becomes of the [found] lines of a receipt, in one write with their food. */
    private suspend fun decide(stored: StoredReceipt, found: List<FoundLine>) {
        val receipt = stored.receipt
        if (receipt == null || found.isEmpty()) return

        withFood { current ->
            // Not from the history before, because the user can say what is not theirs and what a
            // product is meanwhile.
            val lines =
                found
                    .filter { current.isOpen(stored, it.line) }
                    .mapNotNull {
                        val batchId = ReceiptLineId(stored.id, it.line.number).firstBatchId()
                        val match =
                            current.matchOf(it.product)
                                ?: (it.public ?: return@mapNotNull null).food
                        val isNotMine = it.product in current.notMine
                        val outcome =
                            it.line.decide(match, isNotMine, stored.needsConfirmation, batchId)
                        DecidedLine(it.line.number, it.product, outcome)
                    }
            store(
                foods = lines.mapNotNull { it.outcome as? LineOutcome.Added },
                addedAt = stored.countsFrom(receipt),
                command = ReceiptFoodCommand.Decide(stored.id, lines, clock.now()),
            )
        }
    }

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
