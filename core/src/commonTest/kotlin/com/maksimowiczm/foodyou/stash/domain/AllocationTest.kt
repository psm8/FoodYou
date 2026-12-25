package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.bread
import com.maksimowiczm.foodyou.stash.cheese
import com.maksimowiczm.foodyou.stash.packages
import com.maksimowiczm.foodyou.stash.profile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class AllocationTest {
    private val monday = Instant.parse("2026-01-05T12:00:00Z")
    private val friday = Instant.parse("2026-01-09T12:00:00Z")

    private val home = Stash(StashId(), "Home")
    private val work = Stash(StashId(), "Work")

    @Test
    fun allocate_foodInTwoStashes_takesFromTheFirstInPriorityOrder() {
        val atHome = batch(bread(500.0), home)
        val atWork = batch(bread(500.0), work)

        val homeFirst = allocate(entry(bread(200.0)), listOf(home, work), listOf(atWork, atHome))
        val workFirst = allocate(entry(bread(200.0)), listOf(work, home), listOf(atWork, atHome))

        assertEquals(mapOf(atHome.id to 200.grams), homeFirst.taken)
        assertEquals(mapOf(atWork.id to 200.grams), workFirst.taken)
    }

    @Test
    fun allocate_firstStashHasOnlyOtherFood_takesFromTheNextStash() {
        val cheeseAtHome = batch(cheese(500.0), home)
        val atWork = batch(bread(500.0), work)

        val allocation =
            allocate(entry(bread(200.0)), listOf(home, work), listOf(cheeseAtHome, atWork))

        assertEquals(mapOf(atWork.id to 200.grams), allocation.taken)
    }

    @Test
    fun allocate_firstStashRunsOut_reportsTheRestAsMissing() {
        val atHome = batch(bread(100.0), home)
        val atWork = batch(bread(300.0), work)

        val allocation = allocate(entry(bread(200.0)), listOf(home, work), listOf(atHome, atWork))

        assertEquals(Allocation(mapOf(atHome.id to 100.grams), missing = 100.grams), allocation)
    }

    @Test
    fun allocate_twoBatches_emptiesTheOlderFirst() {
        val newer = batch(bread(500.0), home, addedAt = friday)
        val older = batch(bread(100.0), home, addedAt = monday)

        val allocation = allocate(entry(bread(150.0)), listOf(home), listOf(newer, older))

        assertEquals(
            Allocation(mapOf(older.id to 100.grams, newer.id to 50.grams), missing = 0.grams),
            allocation,
        )
    }

    @Test
    fun allocate_foodInNoStash_isNotMissing() {
        val allocation =
            allocate(entry(bread(200.0)), listOf(home), listOf(batch(cheese(500.0), home)))

        assertEquals(Allocation(emptyMap(), missing = 0.grams), allocation)
    }

    @Test
    fun allocate_batchAddedLaterOnTheSameLocalDay_isUsed() {
        // 00:30 and 23:30 on 6 January in Warsaw, two different days in UTC.
        val eatenAt = Instant.parse("2026-01-05T23:30:00Z")
        val batch = batch(bread(500.0), home, addedAt = Instant.parse("2026-01-06T22:30:00Z"))
        val entry = entry(bread(200.0), timestamp = eatenAt)

        val inWarsaw =
            allocate(
                entry,
                BatchScope.FromSource(null),
                listOf(home),
                listOf(batch),
                TimeZone.of("Europe/Warsaw"),
            )
        val inUtc =
            allocate(entry, BatchScope.FromSource(null), listOf(home), listOf(batch), TimeZone.UTC)

        assertEquals(mapOf(batch.id to 200.grams), inWarsaw.taken)
        assertEquals(Allocation(emptyMap(), missing = 0.grams), inUtc)
    }

    @Test
    fun allocate_usedBatchInAnotherTimeZone_rechecksTheDateOnlyWhenTheEntryMoved() {
        // 12:00 and 22:00 on 6 January in Warsaw. In Tokyo the batch was added on 7 January.
        val eatenAt = Instant.parse("2026-01-06T11:00:00Z")
        val entry = entry(bread(200.0), timestamp = eatenAt)
        val batch =
            batch(bread(500.0), home, addedAt = Instant.parse("2026-01-06T21:00:00Z"))
                .copy(taken = mapOf(entry.id to TakenFood(200.grams, eatenAt)))
        fun inTokyo(edited: FoodDiaryEntry) =
            allocate(
                edited,
                BatchScope.OnlyUsed(emptySet()),
                listOf(home),
                listOf(batch),
                TimeZone.of("Asia/Tokyo"),
            )

        val lowered = inTokyo(entry.copy(snapshot = bread(100.0)))
        val moved = inTokyo(entry.copy(timestamp = eatenAt - 1.hours))

        assertEquals(mapOf(batch.id to 100.grams), lowered.taken)
        assertEquals(emptyMap(), moved.taken)
    }

    @Test
    fun allocate_millilitersFromGrams_countsOneMilliliterAsOneGram() {
        val batch = batch(bread(500.0), home)
        val drunk = bread(FoodSnapshotQuantity.Volume(200.milliliters, null, null))

        val allocation = allocate(entry(drunk), listOf(home), listOf(batch))

        assertEquals(mapOf(batch.id to 200.grams), allocation.taken)
    }

    @Test
    fun allocate_untrackedCopy_countsAsTheFoodItWasCopiedFrom() {
        val batch = batch(bread(500.0), home)

        val allocation = allocate(entry(bread(200.0).anonymize()), listOf(home), listOf(batch))

        assertEquals(mapOf(batch.id to 200.grams), allocation.taken)
    }

    @Test
    fun allocate_roundingErrorBeyondTheBatch_touchesNoOtherBatch() {
        val older = batch(bread(packages(1.0 / 3)), home, addedAt = monday)
        val newer = batch(bread(500.0), home, addedAt = friday)

        val allocation = allocate(entry(bread(166.6667)), listOf(home), listOf(older, newer))

        assertEquals(setOf(older.id), allocation.taken.keys)
        assertEquals(0.grams, allocation.missing)
    }

    private fun allocate(entry: FoodDiaryEntry, stashes: List<Stash>, batches: List<Batch>) =
        allocate(entry, BatchScope.FromSource(null), stashes, batches, TimeZone.UTC)

    private fun entry(snapshot: MeasuredFoodSnapshot, timestamp: Instant = friday) =
        FoodDiaryEntry(FoodDiaryEntryId(), setOf(profile), snapshot, timestamp, mealId = null)

    private fun batch(snapshot: MeasuredFoodSnapshot, stash: Stash, addedAt: Instant = monday) =
        Batch(BatchId(), stash.id, snapshot, addedAt)
}
