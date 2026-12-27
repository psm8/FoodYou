package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.StashId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.yield

internal class FakeEventStore(vararg initial: Pair<String, DomainEvent>) : EventStore {
    private val events = MutableStateFlow(initial.toList())

    /** Holds back writes until it is completed. */
    var gate = CompletableDeferred(Unit)

    /** How many more writes the closed [gate] lets through. */
    var writesBeforeGate = 0

    val stored: List<DomainEvent>
        get() = events.value.map { it.second }

    override suspend fun load(stream: String): Iterable<DomainEvent> {
        // Suspends like the real store, so cancelled work stops here.
        yield()
        return events.value.ofStream(stream)
    }

    override fun observe(stream: String): Flow<Iterable<DomainEvent>> = events.map {
        it.ofStream(stream)
    }

    override fun observeAll(streams: List<String>): Flow<Map<String, List<DomainEvent>>> =
        events.map { stored ->
            stored.filter { it.first in streams }.groupBy({ it.first }, { it.second })
        }

    override suspend fun publishAll(eventsByStream: Map<String, List<DomainEvent>>) {
        if (writesBeforeGate == 0) gate.await() else writesBeforeGate--
        events.update { it + eventsByStream.flatMap { (stream, new) -> new.map { stream to it } } }
    }

    private fun List<Pair<String, DomainEvent>>.ofStream(stream: String) = filter {
        it.first == stream
    }
        .map { it.second }
}

internal class FakeBatchRepository : BatchRepository {
    private val batches = MutableStateFlow(emptyMap<BatchId, Batch>())

    override fun observeOpen(): Flow<List<Batch>> = batches.map { all ->
        all.values.filterNot { it.isClosed }.sortedBy { it.addedAt }
    }

    override suspend fun findUsedBy(diaryEntryId: FoodDiaryEntryId): List<Batch> =
        batches.value.values.filter { diaryEntryId in it.taken }

    override suspend fun findIn(stashId: StashId): List<Batch> =
        batches.value.values.filter { it.stashId == stashId }

    override suspend fun findOf(foodId: FoodSnapshotId.Tracked): List<Batch> =
        batches.value.values.filter {
            (it.snapshot.id as? FoodSnapshotId.Anonymous)?.trackedId == foodId ||
                it.snapshot.id == foodId
        }

    override suspend fun save(batch: Batch) = batches.update { it + (batch.id to batch) }
}
