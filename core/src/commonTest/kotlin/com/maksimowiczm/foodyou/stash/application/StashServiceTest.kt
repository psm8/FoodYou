package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.FakeBatchRepository
import com.maksimowiczm.foodyou.stash.FakeEventStore
import com.maksimowiczm.foodyou.stash.addFoods
import com.maksimowiczm.foodyou.stash.bread
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.BatchState
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import com.maksimowiczm.foodyou.stash.profile
import com.maksimowiczm.foodyou.stash.weight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

class StashServiceTest {
    private val monday = Instant.parse("2026-01-05T12:00:00Z")
    private val friday = Instant.parse("2026-01-09T12:00:00Z")

    private val bread = bread(500.0)

    @Test
    fun addFoods_noStash_createsHomeWithTheFood() = runTest {
        val service = stashService()

        service.addFoods(snapshots = listOf(bread), stashId = null, addedAt = monday)

        val home = service.observeStashes().first().single()
        assertEquals("Home", home.name)
        val batch = service.observeBatches().first().single()
        assertEquals(home.id, batch.stashId)
        assertEquals(bread, batch.snapshot)
    }

    @Test
    fun addFoods_twoAtOnceWithoutStash_createsOneHome() = runTest {
        val service = stashService()

        launch { service.addFoods(snapshots = listOf(bread), stashId = null, addedAt = monday) }
        launch { service.addFoods(snapshots = listOf(bread), stashId = null, addedAt = monday) }
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("Home"), service.observeStashes().first().map { it.name })
    }

    @Test
    fun addFoods_sameFoodAgain_createsSecondBatchWithItsOwnDate() = runTest {
        val service = stashService()

        service.addFoods(snapshots = listOf(bread), stashId = null, addedAt = monday)
        service.addFoods(snapshots = listOf(bread), stashId = null, addedAt = friday)

        assertEquals(listOf(monday, friday), service.observeBatches().first().map { it.addedAt })
    }

    @Test
    fun addFoods_threeFoods_createsThreeBatchesInTheChosenStash() = runTest {
        val service = stashService()
        val workId = StashId()
        service.handle(StashListCommand.Create(StashId(), "Home"))
        service.handle(StashListCommand.Create(workId, "Work"))
        val foods = listOf(100, 200, 300).map { bread.weighing(it) }

        service.addFoods(snapshots = foods, stashId = workId, addedAt = monday)

        val batches = service.observeBatches().first()
        assertEquals(foods, batches.map { it.snapshot })
        assertEquals(setOf(workId), batches.map { it.stashId }.toSet())
    }

    @Test
    fun takeFood_twoEntriesAtOnce_bothAreSubtracted() = runTest {
        val service = stashService()
        service.addFoods(snapshots = listOf(bread(100.0)), stashId = null, addedAt = monday)
        service.addFoods(snapshots = listOf(bread(500.0)), stashId = null, addedAt = monday)

        launch { service.takeFood(breadEntry(100.0)) }
        launch { service.takeFood(breadEntry(100.0)) }
        testScheduler.advanceUntilIdle()

        val left = service.observeBatches().first().single().amountLeft
        assertEquals(weight(400.0), left)
    }

    @Test
    fun addFoods_lastFoodRejected_savesNothing() = runTest {
        val service = stashService()

        assertFailsWith<IllegalArgumentException> {
            service.addFoods(
                snapshots = listOf(bread, bread.weighing(0)),
                stashId = null,
                addedAt = monday,
            )
        }

        assertEquals(emptyList(), service.observeBatches().first())
        assertEquals(emptyList(), service.observeStashes().first())
    }

    @Test
    fun addFoods_withoutStash_storesHomeAndBatchesInOneGo() = runTest {
        val store = FakeEventStore()

        stashService(store)
            .addFoods(snapshots = listOf(bread, bread), stashId = null, addedAt = monday)

        assertEquals(listOf(3), store.storedAtOnce)
    }

    private fun MeasuredFoodSnapshot.weighing(grams: Int) =
        copy(quantity = FoodSnapshotQuantity.Weight(grams.grams, null, null))

    @Test
    fun takeFood_twoBatches_storesEverythingInOneGo() = runTest {
        val store = FakeEventStore()
        val service = stashService(store)
        service.addFoods(listOf(bread(100.0), bread(500.0)), stashId = null, addedAt = monday)

        service.takeFood(breadEntry(150.0))

        // Taken and archived for the first batch, taken for the second.
        assertEquals(3, store.storedAtOnce.last())
    }

    @Test
    fun takeFood_readModelMissedAnArchivedBatch_takesFromTheNextBatch() = runTest {
        val store = FakeEventStore()
        val batches = FakeBatchRepository()
        val service = stashService(store, batches)
        service.addFoods(listOf(bread(100.0), bread(500.0)), stashId = null, addedAt = monday)
        val staleBatch = service.observeBatches().first().first()
        service.takeFood(breadEntry(100.0))
        batches.save(staleBatch)

        stashService(store, batches).takeFood(breadEntry(100.0))

        assertEquals(listOf(weight(400.0)), batches.observeOpen().first().map { it.amountLeft })
    }

    @Test
    fun delete_lastStash_nextFoodCreatesHomeAgain() = runTest {
        val service = stashService()
        service.addFoods(listOf(bread), stashId = null, addedAt = monday)
        val first = service.observeStashes().first().single()
        service.handle(StashListCommand.Rename(first.id, "Flat"))

        service.handle(StashListCommand.Delete(first.id))
        assertEquals(emptyList(), service.observeStashes().first())

        service.addFoods(listOf(bread), stashId = first.id, addedAt = friday)
        val home = service.observeStashes().first().single()
        assertEquals("Home", home.name)
        assertEquals(listOf(home.id), service.observeBatches().first().map { it.stashId })
    }

    @Test
    fun delete_appKilledBeforeTheStashIsGone_deletingAgainFinishesIt() = runTest {
        val store = FakeEventStore()
        val batches = FakeBatchRepository()
        val service = stashService(store, batches)
        service.addFoods(listOf(bread(100.0), bread(500.0)), stashId = null, addedAt = monday)
        val stashId = service.observeStashes().first().single().id
        val entry = breadEntry(100.0)
        service.takeFood(entry)
        val beforeDeleting = batches.findIn(stashId)
        store.writesLeft = 1

        assertFailsWith<IllegalStateException> { service.handle(StashListCommand.Delete(stashId)) }
        beforeDeleting.forEach { batches.save(it) }
        assertEquals(listOf(stashId), service.observeStashes().first().map { it.id })

        store.writesLeft = null
        stashService(store, batches).handle(StashListCommand.Delete(stashId))

        assertEquals(emptyList(), service.observeStashes().first())
        assertEquals(
            listOf(BatchState.Removed, BatchState.Removed),
            batches.findIn(stashId).map { it.state },
        )
    }

    @Test
    fun addFoods_cancelledWhileWaitingForItsTurn_stillAddsTheFood() = runTest {
        val service = stashService()

        launch { service.addFoods(listOf(bread), stashId = null, addedAt = monday) }
        val waiting = launch { service.addFoods(listOf(bread), stashId = null, addedAt = friday) }
        launch { waiting.cancel() }
        testScheduler.advanceUntilIdle()

        assertEquals(listOf(monday, friday), service.observeBatches().first().map { it.addedAt })
    }

    private fun breadEntry(grams: Double) =
        FoodDiaryEntry(
            id = FoodDiaryEntryId(),
            profileIds = setOf(profile),
            snapshot = bread(grams),
            timestamp = friday,
            mealId = null,
        )

    private fun stashService(
        store: EventStore = FakeEventStore(),
        batches: BatchRepository = FakeBatchRepository(),
    ) = StashService(store, InMemoryEventNotifier(), batches)
}
