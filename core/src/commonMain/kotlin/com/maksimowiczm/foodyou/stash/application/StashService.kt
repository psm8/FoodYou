package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.asEventSink
import com.maksimowiczm.foodyou.common.event.asHandler
import com.maksimowiczm.foodyou.common.load
import com.maksimowiczm.foodyou.common.observe
import com.maksimowiczm.foodyou.common.plus
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchCommand
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashList
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import com.maksimowiczm.foodyou.stash.domain.StashListEvent
import com.maksimowiczm.foodyou.stash.domain.decide
import com.maksimowiczm.foodyou.stash.domain.stashListDecider
import com.maksimowiczm.foodyou.stash.domain.toStashList
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class StashService(
    private val eventStore: EventStore,
    private val eventNotifier: EventNotifier,
    private val batchRepository: BatchRepository,
) {
    private val stashListHandler =
        stashListDecider.asHandler(eventStore, eventStore + eventNotifier.asEventSink())

    // Loading, deciding and storing are separate steps, so commands run one at a time.
    private val mutex = Mutex()

    suspend fun handle(command: StashListCommand) {
        mutex.withLock {
            val _ = stashListHandler(STASH_LIST_STREAM, command)
        }
    }

    suspend fun addFood(snapshot: MeasuredFoodSnapshot, stashId: StashId?, addedAt: Instant) =
        addFoods(listOf(snapshot), stashId, addedAt)

    /**
     * Adds each food as a new batch to the stash with [stashId], or to the first stash when it is
     * null. Creates a stash named "Home" when there is none. Adds nothing when one is rejected.
     */
    suspend fun addFoods(
        snapshots: List<MeasuredFoodSnapshot>,
        stashId: StashId?,
        addedAt: Instant,
    ) {
        mutex.withLock {
            val existingStashId = stashId ?: firstStashId()
            val targetStashId = existingStashId ?: StashId()

            val events = buildMap {
                if (existingStashId == null) {
                    val home = StashListCommand.Create(targetStashId, "Home")
                    put(STASH_LIST_STREAM, StashList().decide(home))
                }
                snapshots.forEach {
                    val command = BatchCommand.Add(BatchId(), targetStashId, it, addedAt)
                    put("Batch-${command.id.value}", null.decide(command))
                }
            }

            eventStore.publishAll(events)
            eventNotifier.notify(events.values.flatten())
        }
    }

    fun observeStashes(): Flow<List<Stash>> =
        eventStore.observe<StashListEvent>(STASH_LIST_STREAM).map { it.toStashList().stashes }

    fun observeBatches(): Flow<List<Batch>> = batchRepository.observeAll()

    private suspend fun firstStashId(): StashId? =
        eventStore.load<StashListEvent>(STASH_LIST_STREAM).toStashList().stashes.firstOrNull()?.id

    private companion object {
        private const val STASH_LIST_STREAM = "StashList"
    }
}
