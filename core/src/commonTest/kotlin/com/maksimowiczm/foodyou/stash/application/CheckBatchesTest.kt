package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.StashFixture
import com.maksimowiczm.foodyou.stash.addFoods
import com.maksimowiczm.foodyou.stash.bread
import com.maksimowiczm.foodyou.stash.cheese
import com.maksimowiczm.foodyou.stash.domain.BatchCheck
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashSource
import com.maksimowiczm.foodyou.stash.domain.StashSourceEvent
import com.maksimowiczm.foodyou.stash.domain.toChosenSource
import com.maksimowiczm.foodyou.stash.friday
import com.maksimowiczm.foodyou.stash.monday
import com.maksimowiczm.foodyou.stash.packages
import com.maksimowiczm.foodyou.stash.profile
import com.maksimowiczm.foodyou.stash.runStashTest
import com.maksimowiczm.foodyou.stash.toast
import com.maksimowiczm.foodyou.stash.weight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.flow.first

class CheckBatchesTest {
    @Test
    fun checkBatches_eatenOnTwoDays_lowersTheNewerBatchInTheSameWrite() = runStashTest {
        add(bread(500.0))
        add(bread(packages(2.0)), addedAt = friday)
        val writes = eventStore.storedAtOnce.size
        val entries = listOf(eaten(bread(packages(0.5)), monday), eaten(bread(packages(1.0))))

        check(batch = 1, entries, leftGrams = 250.0)

        assertEquals(writes + 1, eventStore.storedAtOnce.size)
        // Once more after the diary has told the stash about the entries.
        repeat(2) { assertEquals(listOf(weight(500.0), packages(0.5)), left()) }
        assertEquals(entries.map { it.snapshot }, entries.map { logged(it.id) })
    }

    @Test
    fun checkBatches_moreLeftThanThereWas_raisesTheBatchBeforeFoodIsTaken() = runStashTest {
        add(bread(100.0))

        check(batch = 0, listOf(eaten(bread(100.0))), leftGrams = 40.0)

        assertEquals(listOf(weight(40.0)), left())
    }

    @Test
    fun checkBatches_partlyThrownAway_leavesWhatWasSaid() = runStashTest {
        add(bread(500.0))

        check(batch = 0, listOf(eaten(bread(100.0))), leftGrams = 150.0)

        assertEquals(listOf(weight(150.0)), left())
    }

    @Test
    fun checkBatches_dishEaten_keepsItsIngredients() = runStashTest {
        add(toast(900.0))
        add(bread(500.0))
        add(cheese(500.0))

        check(batch = 0, listOf(eaten(toast(300.0))), leftGrams = 600.0)

        assertEquals(listOf(weight(600.0), weight(500.0), weight(500.0)), left())
    }

    @Test
    fun checkBatches_30gEatenBeforeTheCheck_isTakenInTheSameWriteAndNotFoundGoneAgain() =
        runStashTest {
            add(bread(500.0))
            val writes = eventStore.storedAtOnce.size
            var checked = emptyList<FoodSnapshotQuantity>()

            stash.checkBatches(
                diary::creationOf,
                listOf(NewDiaryEntry(eaten(bread(30.0)), null)),
                addedAt = friday,
            ) { open, _ ->
                checked = open.map { it.amountLeft }
                val gone = listOf(eaten(bread(350.0)))
                BatchChecksToStore(listOf(BatchCheck(open.single(), gone, 120.grams)), emptyList())
            }

            assertEquals(listOf(weight(470.0)), checked)
            assertEquals(writes + 1, eventStore.storedAtOnce.size)
            assertEquals(listOf(weight(120.0)), left())
        }

    @Test
    fun checkBatches_moreEatenBeforeTheCheckThanThereWas_leavesWhatTheCheckSays() = runStashTest {
        add(bread(10.0))

        stash.checkBatches(
            diary::creationOf,
            listOf(NewDiaryEntry(eaten(bread(30.0)), null)),
            addedAt = friday,
        ) { open, _ ->
            BatchChecksToStore(
                listOf(BatchCheck(open.single(), emptyList(), 50.grams)),
                emptyList(),
            )
        }

        assertEquals(listOf(weight(50.0)), left())
    }

    @Test
    fun checkBatches_eatenFoodIsInNoStash_isNotTakenFromFoodAddedRightAfter() = runStashTest {
        add(cheese(100.0))
        val entry = NewDiaryEntry(eaten(bread(30.0)), null)

        save(entry)
        stash.addFoods(listOf(bread(300.0)), stashId = null, addedAt = friday)

        assertEquals(listOf(weight(100.0), weight(300.0)), left())
        assertEquals(bread(30.0), logged(entry.command.id))
    }

    @Test
    fun checkBatches_lastEntryRejected_storesNothing() = runStashTest {
        add(bread(500.0))
        val accepted = NewDiaryEntry(eaten(bread(100.0)), StashSource.NotFromStash)
        val rejected =
            NewDiaryEntry(eaten(cheese(100.0)).copy(profileIds = emptySet()), source = null)

        assertFailsWith<IllegalArgumentException> { save(accepted, rejected) }

        assertNull(logged(accepted.command.id))
        assertNull(chosenSource(accepted))
        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun checkBatches_firstEntryUsesUpHome_secondIsNotTakenFromHome() = runStashTest {
        add(bread(100.0), stashId = home)
        add(bread(500.0), stashId = work)
        val second = NewDiaryEntry(eaten(bread(100.0)), StashSource.FromStash(home))

        save(
            NewDiaryEntry(eaten(bread(100.0)), source = null),
            second,
            NewDiaryEntry(eaten(bread(100.0)), source = null),
        )

        assertEquals(StashSource.NotFromStash, chosenSource(second))
        assertEquals(listOf(weight(400.0)), left())
    }

    @Test
    fun addFoods_sameIdsAgain_addsThemOnce() = runStashTest {
        val ids = listOf(BatchId(), BatchId())
        val foods = listOf(new(bread(100.0), ids[0]), new(cheese(200.0), ids[1]))

        repeat(2) { stash.addFoods(foods, addedAt = monday) }

        assertEquals(ids, batches().map { it.id })
        assertEquals(1, eventStore.storedAtOnce.size)
    }

    @Test
    fun addFoods_onlySomeIdsAddedBefore_addsTheOthers() = runStashTest {
        val known = new(bread(100.0))
        stash.addFoods(listOf(known), addedAt = monday)

        stash.addFoods(listOf(known, new(cheese(200.0))), addedAt = monday)

        assertEquals(listOf(weight(100.0), weight(200.0)), left())
    }

    private fun new(food: MeasuredFoodSnapshot, id: BatchId = BatchId()) =
        NewBatch(id, food, stashId = null, takesIngredients = false)

    private suspend fun StashFixture.check(
        batch: Int,
        entries: List<FoodDiaryEntryCommand.Create>,
        leftGrams: Double,
    ) =
        stash.checkBatches(diary::creationOf, addedAt = friday) { open, _ ->
            BatchChecksToStore(
                listOf(BatchCheck(open[batch], entries, leftGrams.grams)),
                emptyList(),
            )
        }

    /** Entries without a check. */
    private suspend fun StashFixture.save(vararg entries: NewDiaryEntry) =
        stash.checkBatches(diary::creationOf, entries.toList(), addedAt = friday) { _, _ ->
            BatchChecksToStore(emptyList(), emptyList())
        }

    private suspend fun StashFixture.chosenSource(entry: NewDiaryEntry): StashSource? =
        eventStore
            .load("StashSource-${entry.command.id.id}")
            .filterIsInstance<StashSourceEvent>()
            .toChosenSource()
            ?.source

    private suspend fun StashFixture.logged(id: FoodDiaryEntryId) =
        diary.observe(id).first()?.snapshot

    private fun eaten(food: MeasuredFoodSnapshot, at: Instant = friday) =
        FoodDiaryEntryCommand.Create(FoodDiaryEntryId(), setOf(profile), food, MealId(), at)
}
