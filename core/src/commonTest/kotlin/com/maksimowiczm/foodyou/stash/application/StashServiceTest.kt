package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.FakeBatchRepository
import com.maksimowiczm.foodyou.stash.FakeEventStore
import com.maksimowiczm.foodyou.stash.bread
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
    fun addFood_noStash_createsHomeWithTheFood() = runTest {
        val service = stashService()

        service.addFood(snapshot = bread, stashId = null, addedAt = monday)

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

        assertEquals(listOf(monday, friday), service.observeBatches().first().map { it.addedAt })
    }

    @Test
    fun addFood_chosenStash_leavesTheOtherStashEmpty() = runTest {
        val service = stashService()
        val workId = StashId()
        service.handle(StashListCommand.Create(StashId(), "Home"))
        service.handle(StashListCommand.Create(workId, "Work"))

        service.addFood(snapshot = bread, stashId = workId, addedAt = monday)

        assertEquals(listOf(workId), service.observeBatches().first().map { it.stashId })
    }

    @Test
    fun takeFood_twoEntriesAtOnce_bothAreSubtracted() = runTest {
        val service = stashService()
        service.addFood(snapshot = bread(100.0), stashId = null, addedAt = monday)
        service.addFood(snapshot = bread(500.0), stashId = null, addedAt = monday)

        launch { service.takeFood(breadEntry(100.0)) }
        launch { service.takeFood(breadEntry(100.0)) }
        testScheduler.advanceUntilIdle()

        val left = service.observeBatches().first().single().amountLeft
        assertEquals(weight(400.0), left)
    }

    private fun breadEntry(grams: Double) =
        FoodDiaryEntry(
            id = FoodDiaryEntryId(),
            profileIds = setOf(profile),
            snapshot = bread(grams),
            timestamp = friday,
            mealId = null,
        )

    private fun stashService(): StashService {
        val batches = FakeBatchRepository()
        return StashService(
            FakeEventStore(),
            InMemoryEventNotifier(),
            batches,
            BatchProjection(batches),
        )
    }
}
