package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.TrackedFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.StreamCommand
import com.maksimowiczm.foodyou.common.event.asEventSink
import com.maksimowiczm.foodyou.common.event.asHandler
import com.maksimowiczm.foodyou.common.event.forStream
import com.maksimowiczm.foodyou.common.event.handleTogether
import com.maksimowiczm.foodyou.common.load
import com.maksimowiczm.foodyou.common.observe
import com.maksimowiczm.foodyou.common.plus
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchAmount
import com.maksimowiczm.foodyou.stash.domain.BatchCommand
import com.maksimowiczm.foodyou.stash.domain.BatchEvent
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.BatchScope
import com.maksimowiczm.foodyou.stash.domain.ChosenSource
import com.maksimowiczm.foodyou.stash.domain.EntryStashes
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashCorrectionReason
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import com.maksimowiczm.foodyou.stash.domain.StashListEvent
import com.maksimowiczm.foodyou.stash.domain.StashSource
import com.maksimowiczm.foodyou.stash.domain.StashSourceCommand
import com.maksimowiczm.foodyou.stash.domain.StashSourceEvent
import com.maksimowiczm.foodyou.stash.domain.TakenFood
import com.maksimowiczm.foodyou.stash.domain.afterSaving
import com.maksimowiczm.foodyou.stash.domain.allocate
import com.maksimowiczm.foodyou.stash.domain.batchDecider
import com.maksimowiczm.foodyou.stash.domain.cook
import com.maksimowiczm.foodyou.stash.domain.dateIn
import com.maksimowiczm.foodyou.stash.domain.food
import com.maksimowiczm.foodyou.stash.domain.leftBefore
import com.maksimowiczm.foodyou.stash.domain.leftByDishes
import com.maksimowiczm.foodyou.stash.domain.needsOf
import com.maksimowiczm.foodyou.stash.domain.preview
import com.maksimowiczm.foodyou.stash.domain.stashListDecider
import com.maksimowiczm.foodyou.stash.domain.stashSourceDecider
import com.maksimowiczm.foodyou.stash.domain.toChosenSource
import com.maksimowiczm.foodyou.stash.domain.toCommands
import com.maksimowiczm.foodyou.stash.domain.toStashList
import kotlin.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone

class StashService(
    private val eventStore: EventStore,
    eventNotifier: EventNotifier,
    private val batchRepository: BatchRepository,
) {
    private val projection = BatchProjection(eventStore, batchRepository)

    // The next command decides from the read model, so it is updated before this one ends.
    private val afterStore = projection + eventNotifier.asEventSink()
    private val stashListHandler = stashListDecider.asHandler(eventStore, eventStore + afterStore)
    private val batchHandler = batchDecider.asHandler(eventStore, eventStore + afterStore)
    private val stashSourceHandler =
        stashSourceDecider.asHandler(eventStore, eventStore + afterStore)

    // Loading, deciding and storing are separate steps, so commands run one at a time.
    private val mutex = Mutex()

    private var isReadModelChecked = false

    // Not cancellable: a stored event that misses the read model would stay invisible, and a
    // command that waits for its turn must not be dropped when the user leaves the screen.
    private suspend fun runCommand(command: suspend () -> Unit) =
        withContext(NonCancellable) {
            mutex.withLock {
                if (!isReadModelChecked) refreshOpenBatches()
                command()
            }
        }

    /**
     * Repairs open batches that missed later events because the app was killed before the read
     * model was updated. A new batch that never reached the read model is not found.
     */
    private suspend fun refreshOpenBatches() {
        batchRepository.observeOpen().first().forEach { projection.refresh(batchStream(it.id)) }
        isReadModelChecked = true
    }

    /** Deleting a stash removes its batches too, the used-up ones included. */
    suspend fun handle(command: StashListCommand) {
        runCommand {
            // Before the stash: if the app is killed in between, deleting it again finishes this.
            if (command is StashListCommand.Delete)
                removeBatches(batchRepository.findIn(command.id))
            val _ = stashListHandler(STASH_LIST_STREAM, command)
        }
    }

    private suspend fun removeBatches(batches: List<Batch>) =
        handleTogether(
            batches.map { batchDecider.forStream(batchStream(it.id), BatchCommand.Remove) }
        )

    private suspend fun handleTogether(commands: List<StreamCommand>) =
        handleTogether(commands, store = eventStore, afterStore = afterStore)

    /**
     * Moves the whole batch to the stash with [stashId]. Diary entries that used it follow it
     * there. Changes nothing when that stash has been deleted.
     */
    suspend fun moveBatch(id: BatchId, stashId: StashId) {
        runCommand {
            if (loadStashes().any { it.id == stashId }) {
                val _ = batchHandler(batchStream(id), BatchCommand.Move(stashId))
            }
        }
    }

    /**
     * Makes the open batches of [food] follow an edit of it, with sizes that are null when unknown.
     */
    suspend fun changeFood(
        food: TrackedFoodSnapshot,
        servingQuantity: AbsoluteQuantity?,
        packageQuantity: AbsoluteQuantity?,
    ) {
        runCommand {
            val open = batchRepository.findOf(food.id).filterNot { it.isClosed }
            handleTogether(
                open.map {
                    batchDecider.forStream(
                        batchStream(it.id),
                        BatchCommand.ChangeFood(food, servingQuantity, packageQuantity),
                    )
                }
            )
        }
    }

    /** Removes the batches of a deleted food, the used-up ones included. */
    suspend fun removeFood(id: FoodSnapshotId.Tracked) {
        runCommand { removeBatches(batchRepository.findOf(id)) }
    }

    /**
     * Adds each food as a new batch to the stash with [stashId], or to the first stash when it is
     * null or deleted. Creates a stash named "Home" when there is none. Adds nothing when one is
     * rejected.
     *
     * A food whose id in [ids] was added before is left out, so that adding a list can be repeated.
     *
     * The ingredients of the foods in [takingIngredients] are taken out of the stashes as [cook]
     * does. [alongside] can give more commands for the added foods. All of it is stored in one
     * write.
     */
    suspend fun addFoods(
        snapshots: List<MeasuredFoodSnapshot>,
        stashId: StashId?,
        addedAt: Instant,
        ids: List<BatchId> = snapshots.map { BatchId() },
        takingIngredients: Set<BatchId> = emptySet(),
        alongside: (AddedFoods) -> List<StreamCommand> = { emptyList() },
    ) {
        runCommand {
            val batches =
                ids.zip(snapshots) { id, food ->
                    NewBatch(id, food, stashId, takesIngredients = id in takingIngredients)
                }
            val added = withoutKnown(batches)
            if (added.isEmpty()) return@runCommand

            val (used, after) = openStashes().cook(added.takingIngredients())
            val corrections =
                after.batches
                    .filter { it.id in used }
                    .map { batchDecider.forStream(batchStream(it.id), it.leftByDishes()) }
            handleTogether(
                addToStashes(added, after.stashes, addedAt) +
                    corrections +
                    alongside(AddedFoods(added.map { it.id }.toSet(), used))
            )
        }
    }

    /** The app can have been killed before a known batch reached the read model. */
    private suspend fun withoutKnown(batches: List<NewBatch>): List<NewBatch> {
        val (known, new) =
            batches.partition { eventStore.load<BatchEvent>(batchStream(it.id)).any() }
        known.forEach { projection.refresh(batchStream(it.id)) }
        return new
    }

    private fun List<NewBatch>.takingIngredients() = filter { it.takesIngredients }.map { it.food }

    private fun addToStashes(
        batches: List<NewBatch>,
        stashes: List<Stash>,
        addedAt: Instant,
    ): List<StreamCommand> {
        if (batches.isEmpty()) return emptyList()

        val otherwise = stashes.firstOrNull()?.id ?: StashId()
        val createHome =
            stashListDecider.forStream(
                STASH_LIST_STREAM,
                StashListCommand.Create(otherwise, "Home"),
            )
        val addBatches = batches.map { batch ->
            val stashId = stashes.find { it.id == batch.stashId }?.id ?: otherwise
            batchDecider.forStream(
                batchStream(batch.id),
                BatchCommand.Add(batch.id, stashId, batch.food, addedAt),
            )
        }
        return if (stashes.isEmpty()) listOf(createHome) + addBatches else addBatches
    }

    /**
     * Makes [amountLeft] what is left in the batch. For food that was eaten, create a diary entry
     * with [StashSource.FromBatch] instead: it lowers the batch, and doing both would do it twice.
     */
    suspend fun correctAmount(
        id: BatchId,
        amountLeft: FoodSnapshotQuantity,
        reason: StashCorrectionReason,
    ) {
        runCommand {
            val _ = batchHandler(batchStream(id), BatchCommand.Correct(amountLeft, reason))
        }
    }

    /**
     * Logs what a leftover check found to be eaten, with the command from [creationOf], and makes
     * the rest of each batch what is really left. All of it is stored in one write: a check that
     * was interrupted either never happened or finds nothing gone when it is repeated.
     *
     * The [newBatches] are added in the same write. Those not added before take their ingredients
     * out first, then the entries [eatenBefore] take their food. [check] gets the batches that had
     * food left, oldest first, with what these leave. The new ones are not among them.
     */
    suspend fun checkBatches(
        creationOf: (FoodDiaryEntryCommand.Create) -> StreamCommand,
        eatenBefore: List<NewDiaryEntry> = emptyList(),
        newBatches: List<NewBatch> = emptyList(),
        addedAt: Instant,
        check: suspend (List<Batch>, AddedFoods) -> BatchChecksToStore,
    ) {
        runCommand {
            val added = withoutKnown(newBatches)
            val withFood = observeBatches().first().map { it.id }.toSet()
            val (used, afterCooking) = openStashes().cook(added.takingIngredients())
            val (sources, stashes) = takeInOrder(eatenBefore, afterCooking)
            val batches = stashes.batches.filter { it.id in withFood }
            val (checks, alongside) = check(batches, AddedFoods(added.map { it.id }.toSet(), used))

            val eatenIds = eatenBefore.map { it.command.id }
            val checksById = checks.associateBy { it.batch.id }
            val changes = batches.mapNotNull { batch ->
                val taken = batch.taken.filterKeys { it in eatenIds }
                val check = checksById[batch.id]
                val cooked =
                    afterCooking.batches
                        .find { it.id == batch.id && it.id in used }
                        ?.leftByDishes(found = check?.leftBefore(taken) ?: 0.grams)
                val commands =
                    listOfNotNull(cooked) +
                        (check?.toCommands(taken)
                            ?: taken.map { (id, food) -> BatchCommand.SetTaken(id, food) })
                if (commands.isEmpty()) null
                else batchDecider.forStream(batchStream(batch.id), commands)
            }
            val takenIds = batches.flatMap { it.taken.keys }.toSet()
            val choices = eatenIds.mapNotNull { id ->
                // The stash hears of the entry later, when it can have new food of this kind.
                val source = sources[id] ?: StashSource.NotFromStash.takeIf { id !in takenIds }
                source?.let { chooseSource(id, it) }
            }
            val entries =
                (eatenBefore.map { it.command } + checks.flatMap { it.eaten }).map(creationOf)
            handleTogether(
                addToStashes(added, stashes.stashes, addedAt) +
                    changes +
                    choices +
                    entries +
                    alongside
            )
        }
    }

    /**
     * Creates a diary entry with the command from [creationOf], and remembers in the same write
     * where it takes its food from. Without a chosen source, the first stash that has the food is
     * used.
     */
    suspend fun createDiaryEntry(
        entry: NewDiaryEntry,
        creationOf: (FoodDiaryEntryCommand.Create) -> StreamCommand,
    ) {
        runCommand {
            val (sources) = takeInOrder(listOf(entry), openStashes())
            val choices = sources.map { (id, source) -> chooseSource(id, source) }
            handleTogether(choices + creationOf(entry.command))
        }
    }

    private suspend fun openStashes() =
        EntryStashes(
            stashes = loadStashes(),
            batches = batchRepository.observeOpen().first(),
            released = emptySet(),
        )

    /** The sources to store with new [entries], and the [stashes] after all of them took food. */
    private fun takeInOrder(
        entries: List<NewDiaryEntry>,
        stashes: EntryStashes,
    ): Pair<Map<FoodDiaryEntryId, StashSource>, EntryStashes> {
        val timeZone = TimeZone.currentSystemDefault()
        var left = stashes
        val sources = buildMap {
            entries.forEach { new ->
                val entry = new.toEntry()
                left.preview(entry, saved = null, new.source, timeZone).toStore?.let {
                    put(entry.id, it)
                }
                left = left.afterSaving(entry, new.source, timeZone)
            }
        }
        return sources to left
    }

    private fun chooseSource(id: FoodDiaryEntryId, source: StashSource) =
        stashSourceDecider.forStream(
            stashSourceStream(id),
            StashSourceCommand.Choose(id, source, released = emptySet()),
        )

    /**
     * Makes a [saved] diary entry take its food from the [chosen] source and gives back what it
     * took elsewhere. Changes nothing without a choice.
     *
     * Call this with the edited [entry] before saving it. Otherwise the edit would first be taken
     * from the old source and could use it up.
     */
    suspend fun changeSource(entry: FoodDiaryEntry, saved: FoodDiaryEntry, chosen: StashSource?) {
        runCommand {
            val source = sourceToStore(entry, saved, chosen)
            if (source != null) followNewSource(entry, source)
        }
    }

    private suspend fun followNewSource(entry: FoodDiaryEntry, source: StashSource) {
        val used = batchRepository.findUsedBy(entry.id)
        val scope = BatchScope.FromSource(source)
        val kept =
            needsOf(entry, scope, loadStashes(), withOpen(used), TimeZone.currentSystemDefault())
                .values
                .flatMap { it.batches }
                .map { it.id }
        val choice =
            stashSourceDecider.forStream(
                stashSourceStream(entry.id),
                StashSourceCommand.Choose(entry.id, source, used.map { it.id }.toSet() - kept),
            )
        followEntry(entry, used, scope, choice)
    }

    /** Takes the food of a new diary entry from the chosen source. */
    suspend fun takeFood(entry: FoodDiaryEntry) {
        runCommand {
            val used = batchRepository.findUsedBy(entry.id)
            // Announced twice, or it took its food when it was logged.
            if (used.isNotEmpty()) return@runCommand
            val source = loadChosenSource(entry.id)?.source ?: StashSource.Automatic
            followEntry(entry, used, BatchScope.FromSource(source))
        }
    }

    /** Makes the batches an edited diary entry uses follow it. No other batch changes. */
    suspend fun adjustTakenFood(entry: FoodDiaryEntry) {
        runCommand {
            val used = batchRepository.findUsedBy(entry.id)
            followEntry(entry, used, BatchScope.OnlyUsed(loadReleased(entry.id)))
        }
    }

    /**
     * Remembers the new time of an entry that moved within its day. It keeps what it took, even if
     * its food has another size since.
     */
    suspend fun keepTakenFood(entry: FoodDiaryEntry) {
        runCommand {
            val timeZone = TimeZone.currentSystemDefault()
            // An entry moved to another day has to be followed, and that change can come later.
            val kept =
                batchRepository
                    .findUsedBy(entry.id)
                    .associate { it.id to it.taken.getValue(entry.id) }
                    .filterValues {
                        it.entryTimestamp.dateIn(timeZone) == entry.timestamp.dateIn(timeZone)
                    }
            setTaken(entry.id, kept.mapValues { it.value.copy(entryTimestamp = entry.timestamp) })
        }
    }

    /** Gives back what a deleted diary entry took. */
    suspend fun returnFood(diaryEntryId: FoodDiaryEntryId) {
        runCommand {
            val open = batchRepository.findUsedBy(diaryEntryId).filterNot { it.isClosed }
            val nothing = open.associate {
                it.id to it.taken.getValue(diaryEntryId).copy(amount = BatchAmount())
            }
            setTaken(diaryEntryId, nothing)
        }
    }

    private suspend fun followEntry(
        entry: FoodDiaryEntry,
        used: List<Batch>,
        scope: BatchScope,
        choice: StreamCommand? = null,
    ) {
        val timeZone = TimeZone.currentSystemDefault()
        val allocated = allocate(entry, scope, loadStashes(), withOpen(used), timeZone).taken
        val changed = allocated.keys + used.filterNot { it.isClosed }.map { it.id }
        setTaken(
            entry.id,
            changed.associateWith { TakenFood(allocated[it] ?: BatchAmount(), entry.timestamp) },
            choice,
        )
    }

    private suspend fun withOpen(used: List<Batch>): List<Batch> =
        (used + batchRepository.observeOpen().first()).distinctBy { it.id }

    /** One write for all batches and the [choice], so an entry is never followed halfway. */
    private suspend fun setTaken(
        diaryEntryId: FoodDiaryEntryId,
        taken: Map<BatchId, TakenFood>,
        choice: StreamCommand? = null,
    ) =
        handleTogether(
            listOfNotNull(choice) +
                taken.map { (batchId, food) ->
                    batchDecider.forStream(
                        batchStream(batchId),
                        BatchCommand.SetTaken(diaryEntryId, food),
                    )
                }
        )

    private suspend fun loadChosenSource(id: FoodDiaryEntryId): ChosenSource? =
        eventStore.load<StashSourceEvent>(stashSourceStream(id)).toChosenSource()

    private suspend fun loadReleased(id: FoodDiaryEntryId): Set<BatchId> =
        loadChosenSource(id)?.released.orEmpty()

    /** Decides from the same preview the entry form shows, so the two agree. */
    private suspend fun sourceToStore(
        entry: FoodDiaryEntry,
        saved: FoodDiaryEntry,
        chosen: StashSource?,
    ): StashSource? =
        observeStashesFor(entry.id)
            .first()
            .preview(entry, saved, chosen, TimeZone.currentSystemDefault())
            .toStore

    /** Observes what the entry form needs to preview the source of a diary entry. */
    fun observeStashesFor(diaryEntryId: FoodDiaryEntryId): Flow<EntryStashes> =
        combine(
            observeStashes(),
            batchRepository.observeOpen(),
            eventStore.observe<StashSourceEvent>(stashSourceStream(diaryEntryId)),
        ) { stashes, open, choices ->
            EntryStashes(
                stashes = stashes,
                batches = (batchRepository.findUsedBy(diaryEntryId) + open).distinctBy { it.id },
                released = choices.toChosenSource()?.released.orEmpty(),
            )
        }

    fun observeStashes(): Flow<List<Stash>> =
        eventStore.observe<StashListEvent>(STASH_LIST_STREAM).map { it.toStashList().stashes }

    /** Observes the batches that have food left, oldest first. */
    fun observeBatches(): Flow<List<Batch>> =
        batchRepository.observeOpen().map { batches -> batches.filterNot { it.hasNothingLeft } }

    /** Observes whether a stash has the food or an untracked copy of it. */
    fun observeHasFood(id: FoodSnapshotId.Tracked): Flow<Boolean> =
        observeBatches().map { batches ->
            batches.any { it.snapshot.id.food == id }
        }

    private suspend fun loadStashes(): List<Stash> =
        eventStore.load<StashListEvent>(STASH_LIST_STREAM).toStashList().stashes

    private fun batchStream(id: BatchId) = "Batch-${id.value}"

    private fun stashSourceStream(id: FoodDiaryEntryId) = "StashSource-${id.id}"

    private companion object {
        private const val STASH_LIST_STREAM = "StashList"
    }
}
