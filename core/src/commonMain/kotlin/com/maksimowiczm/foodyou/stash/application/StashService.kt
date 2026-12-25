package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.asEventSink
import com.maksimowiczm.foodyou.common.event.asHandler
import com.maksimowiczm.foodyou.common.event.forStream
import com.maksimowiczm.foodyou.common.event.handleTogether
import com.maksimowiczm.foodyou.common.load
import com.maksimowiczm.foodyou.common.observe
import com.maksimowiczm.foodyou.common.plus
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchCommand
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import com.maksimowiczm.foodyou.stash.domain.StashListEvent
import com.maksimowiczm.foodyou.stash.domain.TakenFood
import com.maksimowiczm.foodyou.stash.domain.allocate
import com.maksimowiczm.foodyou.stash.domain.batchDecider
import com.maksimowiczm.foodyou.stash.domain.stashListDecider
import com.maksimowiczm.foodyou.stash.domain.toStashList
import kotlin.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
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

    // Loading, deciding and storing are separate steps, so commands run one at a time.
    private val mutex = Mutex()

    private var isReadModelChecked = false

    // Not cancellable: a stored event that misses the read model would stay invisible.
    private suspend fun runCommand(command: suspend () -> Unit) = mutex.withLock {
        withContext(NonCancellable) {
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

    suspend fun handle(command: StashListCommand) {
        runCommand {
            val _ = stashListHandler(STASH_LIST_STREAM, command)
        }
    }

    /**
     * Adds each food as a new batch to the stash with [stashId], or to the first stash when it is
     * null. Creates a stash named "Home" when there is none. Adds nothing when one is rejected.
     */
    suspend fun addFoods(
        snapshots: List<MeasuredFoodSnapshot>,
        stashId: StashId?,
        addedAt: Instant,
    ) {
        runCommand {
            val existingStashId = stashId ?: firstStashId()
            val targetStashId = existingStashId ?: StashId()

            val createHome =
                stashListDecider.forStream(
                    STASH_LIST_STREAM,
                    StashListCommand.Create(targetStashId, "Home"),
                )
            val addBatches = snapshots.map {
                val command = BatchCommand.Add(BatchId(), targetStashId, it, addedAt)
                batchDecider.forStream(batchStream(command.id), command)
            }

            handleTogether(
                commands =
                    if (existingStashId == null) listOf(createHome) + addBatches else addBatches,
                store = eventStore,
                afterStore = afterStore,
            )
        }
    }

    /** Takes the food of a new diary entry from the first stash that has it. */
    suspend fun takeFood(entry: FoodDiaryEntry) {
        runCommand { followEntry(entry, isNew = true) }
    }

    /** Makes the batches an edited diary entry used follow it. No other batch changes. */
    suspend fun adjustTakenFood(entry: FoodDiaryEntry) {
        runCommand { followEntry(entry, isNew = false) }
    }

    /** Gives back what a deleted diary entry took. */
    suspend fun returnFood(diaryEntryId: FoodDiaryEntryId) {
        runCommand {
            val open = batchRepository.findUsedBy(diaryEntryId).filterNot { it.isArchived }
            val nothing = open.associate {
                it.id to it.taken.getValue(diaryEntryId).copy(amount = 0.grams)
            }
            setTaken(diaryEntryId, nothing)
        }
    }

    private suspend fun followEntry(entry: FoodDiaryEntry, isNew: Boolean) {
        val used = batchRepository.findUsedBy(entry.id)
        val batches = (used + batchRepository.observeOpen().first()).distinctBy { it.id }
        val timeZone = TimeZone.currentSystemDefault()
        val allocated = allocate(entry, isNew, loadStashes(), batches, timeZone).taken
        val changed = allocated.keys + used.filterNot { it.isArchived }.map { it.id }
        setTaken(
            entry.id,
            changed.associateWith { TakenFood(allocated[it] ?: 0.grams, entry.timestamp) },
        )
    }

    /** One write for all batches, so an entry is never followed halfway. */
    private suspend fun setTaken(diaryEntryId: FoodDiaryEntryId, taken: Map<BatchId, TakenFood>) =
        handleTogether(
            commands =
                taken.map { (batchId, food) ->
                    batchDecider.forStream(
                        batchStream(batchId),
                        BatchCommand.SetTaken(diaryEntryId, food),
                    )
                },
            store = eventStore,
            afterStore = afterStore,
        )

    fun observeStashes(): Flow<List<Stash>> =
        eventStore.observe<StashListEvent>(STASH_LIST_STREAM).map { it.toStashList().stashes }

    fun observeBatches(): Flow<List<Batch>> = batchRepository.observeOpen()

    private suspend fun firstStashId(): StashId? = loadStashes().firstOrNull()?.id

    private suspend fun loadStashes(): List<Stash> =
        eventStore.load<StashListEvent>(STASH_LIST_STREAM).toStashList().stashes

    private fun batchStream(id: BatchId) = "Batch-${id.value}"

    private companion object {
        private const val STASH_LIST_STREAM = "StashList"
    }
}
