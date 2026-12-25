package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.EventSink
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.DomainEvent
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
import com.maksimowiczm.foodyou.stash.domain.BatchEvent
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import com.maksimowiczm.foodyou.stash.domain.StashListEvent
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
    batchProjection: BatchProjection,
) {
    // The next command decides from the read model, so it is updated before this one ends.
    private val readModel =
        EventSink<DomainEvent> { _, events ->
            events.filterIsInstance<BatchEvent>().forEach { batchProjection.handle(it) }
        }
    private val followUp = readModel + eventNotifier.asEventSink()
    private val stashListHandler = stashListDecider.asHandler(eventStore, eventStore + followUp)
    private val batchHandler = batchDecider.asHandler(eventStore, eventStore + followUp)

    // Loading, deciding and storing are separate steps, so commands run one at a time.
    private val mutex = Mutex()

    // Not cancellable: a stored event that misses the read model would stay invisible.
    private suspend fun runCommand(command: suspend () -> Unit) = mutex.withLock {
        withContext(NonCancellable) { command() }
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
                sink = followUp,
            )
        }
    }

    /** Takes the food of a new diary entry from the first stash that has it. */
    suspend fun takeFood(entry: FoodDiaryEntry) {
        runCommand {
            val used = batchRepository.findUsedBy(entry.id)
            takeFrom(used.ifEmpty { batchRepository.observeOpen().first() }, entry)
        }
    }

    /** Makes the batches an edited diary entry used follow it. No other batch changes. */
    suspend fun adjustTakenFood(entry: FoodDiaryEntry) {
        runCommand { takeFrom(batchRepository.findUsedBy(entry.id), entry) }
    }

    /** Gives back what a deleted diary entry took. */
    suspend fun returnFood(diaryEntryId: FoodDiaryEntryId) {
        runCommand {
            batchRepository.findUsedBy(diaryEntryId).forEach {
                setTaken(it, diaryEntryId, 0.grams)
            }
        }
    }

    private suspend fun takeFrom(batches: List<Batch>, entry: FoodDiaryEntry) {
        val taken = allocate(entry, loadStashes(), batches, TimeZone.currentSystemDefault()).taken
        batches.forEach { setTaken(it, entry.id, taken[it.id] ?: 0.grams) }
    }

    private suspend fun setTaken(batch: Batch, diaryEntryId: FoodDiaryEntryId, amount: Weight) {
        if (batch.isArchived || amount == (batch.taken[diaryEntryId] ?: 0.grams)) return
        val _ = batchHandler(batchStream(batch.id), BatchCommand.SetTaken(diaryEntryId, amount))
    }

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
