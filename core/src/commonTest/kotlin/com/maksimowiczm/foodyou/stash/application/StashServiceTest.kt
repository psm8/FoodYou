package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.common.event.subscribe
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield

class StashServiceTest {
    private val monday = Instant.parse("2026-01-05T12:00:00Z")
    private val friday = Instant.parse("2026-01-09T12:00:00Z")

    private val bread =
        MeasuredFoodSnapshot(
            snapshot =
                TrackedLeafFoodSnapshot(
                    id = FoodSnapshotId.OpenFoodFacts("123"),
                    name = FoodName(fallback = "Bread"),
                    brand = null,
                    image = null,
                    nutritionFacts = NutritionFacts(),
                ),
            quantity = FoodSnapshotQuantity.Weight(500.grams, null, null),
        )

    @Test
    fun addFood_noStash_createsHomeWithTheFood() = runTest {
        val service = stashService()

        service.addFood(snapshot = bread, stashId = null, addedAt = monday)
        runCurrent()

        val home = service.observeStashes().first().single()
        assertEquals("Home", home.name)
        val batch = service.observeBatches().first().single()
        assertEquals(home.id, batch.stashId)
        assertEquals(bread, batch.snapshot)
    }

    @Test
    fun addFood_zeroAmountWithoutStash_createsNoStash() = runTest {
        val service = stashService()
        val nothing = bread.copy(quantity = FoodSnapshotQuantity.Weight(0.grams, null, null))

        assertFailsWith<IllegalArgumentException> {
            service.addFood(snapshot = nothing, stashId = null, addedAt = monday)
        }

        assertEquals(emptyList(), service.observeStashes().first())
    }

    @Test
    fun addFood_twoAtOnceWithoutStash_createsOneHome() = runTest {
        val service = stashService()

        launch { service.addFood(snapshot = bread, stashId = null, addedAt = monday) }
        launch { service.addFood(snapshot = bread, stashId = null, addedAt = monday) }
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("Home"), service.observeStashes().first().map { it.name })
    }

    @Test
    fun addFood_sameFoodAgain_createsSecondBatchWithItsOwnDate() = runTest {
        val service = stashService()

        service.addFood(snapshot = bread, stashId = null, addedAt = monday)
        service.addFood(snapshot = bread, stashId = null, addedAt = friday)
        runCurrent()

        assertEquals(listOf(monday, friday), service.observeBatches().first().map { it.addedAt })
    }

    @Test
    fun addFood_chosenStash_leavesTheOtherStashEmpty() = runTest {
        val service = stashService()
        val workId = StashId()
        service.handle(StashListCommand.Create(StashId(), "Home"))
        service.handle(StashListCommand.Create(workId, "Work"))

        service.addFood(snapshot = bread, stashId = workId, addedAt = monday)
        runCurrent()

        assertEquals(listOf(workId), service.observeBatches().first().map { it.stashId })
    }

    private fun TestScope.stashService(): StashService {
        val notifier = InMemoryEventNotifier()
        val batches = FakeBatchRepository()
        val _ = notifier.subscribe(backgroundScope, BatchProjection(batches))
        runCurrent()
        return StashService(FakeEventStore(), notifier, batches)
    }
}

private class FakeBatchRepository : BatchRepository {
    private val batches = MutableStateFlow(emptyList<Batch>())

    override fun observeAll(): Flow<List<Batch>> = batches

    override suspend fun save(batch: Batch) = batches.update { all ->
        all.filterNot { it.id == batch.id } + batch
    }
}

private class FakeEventStore : EventStore {
    private val events = MutableStateFlow(emptyList<Pair<String, DomainEvent>>())

    override suspend fun load(stream: String): Iterable<DomainEvent> {
        val loaded = events.value.ofStream(stream)
        // Suspends like the real store, so commands that are not serialized interleave.
        yield()
        return loaded
    }

    override fun observe(stream: String): Flow<Iterable<DomainEvent>> = events.map {
        it.ofStream(stream)
    }

    override suspend fun publish(stream: String, events: Iterable<DomainEvent>) =
        this.events.update { all -> all + events.map { stream to it } }

    private fun List<Pair<String, DomainEvent>>.ofStream(stream: String) = filter {
        it.first == stream
    }
        .map { it.second }
}
