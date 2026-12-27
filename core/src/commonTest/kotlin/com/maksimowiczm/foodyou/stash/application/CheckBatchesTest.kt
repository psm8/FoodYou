package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.StashFixture
import com.maksimowiczm.foodyou.stash.bread
import com.maksimowiczm.foodyou.stash.cheese
import com.maksimowiczm.foodyou.stash.domain.BatchCheck
import com.maksimowiczm.foodyou.stash.domain.BatchId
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
            ) { open ->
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

        stash.checkBatches(diary::creationOf, listOf(NewDiaryEntry(eaten(bread(30.0)), null))) {
            open ->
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

        stash.checkBatches(diary::creationOf, listOf(entry)) {
            BatchChecksToStore(emptyList(), emptyList())
        }
        stash.addFoods(listOf(bread(300.0)), stashId = null, addedAt = friday)

        assertEquals(listOf(weight(100.0), weight(300.0)), left())
        assertEquals(bread(30.0), logged(entry.command.id))
    }

    @Test
    fun addFoods_sameIdsAgain_addsThemOnce() = runStashTest {
        val ids = listOf(BatchId(), BatchId())
        val foods = listOf(bread(100.0), cheese(200.0))

        repeat(2) { stash.addFoods(foods, stashId = null, addedAt = monday, ids = ids) }

        assertEquals(ids, batches().map { it.id })
        assertEquals(1, eventStore.storedAtOnce.size)
    }

    @Test
    fun addFoods_onlySomeIdsAddedBefore_failsInsteadOfDroppingTheOthers() = runStashTest {
        val known = BatchId()
        stash.addFoods(listOf(bread(100.0)), stashId = null, addedAt = monday, ids = listOf(known))

        assertFailsWith<IllegalArgumentException> {
            stash.addFoods(
                listOf(bread(100.0), cheese(200.0)),
                stashId = null,
                addedAt = monday,
                ids = listOf(known, BatchId()),
            )
        }
    }

    private suspend fun StashFixture.check(
        batch: Int,
        entries: List<FoodDiaryEntryCommand.Create>,
        leftGrams: Double,
    ) =
        stash.checkBatches(diary::creationOf) { open ->
            BatchChecksToStore(
                listOf(BatchCheck(open[batch], entries, leftGrams.grams)),
                emptyList(),
            )
        }

    private suspend fun StashFixture.logged(id: FoodDiaryEntryId) =
        diary.observe(id).first()?.snapshot

    private fun eaten(food: MeasuredFoodSnapshot, at: Instant = friday) =
        FoodDiaryEntryCommand.Create(FoodDiaryEntryId(), setOf(profile), food, MealId(), at)
}
