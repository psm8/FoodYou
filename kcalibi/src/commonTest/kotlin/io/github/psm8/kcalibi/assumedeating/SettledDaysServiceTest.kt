package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import io.github.psm8.kcalibi.stash.addFoods
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

class SettledDaysServiceTest {
    private val lunch = meal("Lunch", from = 12, until = 14)
    private val dinner = meal("Dinner", from = 16, until = 19)
    private val fixture = EatingFixture(lunch, dinner)
    private val eventStore = fixture.eventStore

    private val mondayAt12 = instant("2026-01-05T12:30")
    private val on15th = instant("2026-01-15T08:00")

    private val salad = food("Salad", grams(300.0))
    private val meat = food("Meat", grams(1300.0), kilocaloriesPer100g = 250.0)

    @Test
    fun saladAssumed8DaysAgo_isAnUntrackedEntryOfTheFirstProfileAndLeavesTheStash() =
        fixture.runConnectedTest {
            fixture.add(salad, addedAt = mondayAt12)

            fixture.service.logSettledDays(mondayAt12 + 8.days)
            testScheduler.runCurrent()

            val entry = fixture.logged().single()
            assertEquals(5 to lunch.id, entry.day to entry.mealId)
            assertEquals(setOf(fixture.first.id), entry.profileIds)
            assertEquals(salad.quantity, entry.snapshot.quantity)
            assertEquals<FoodSnapshotId?>(
                salad.id,
                assertIs<FoodSnapshotId.Anonymous>(entry.snapshot.id).trackedId,
            )
            assertEquals(emptyList(), fixture.stashService.observeBatches().first())
        }

    @Test
    fun trackedCheckBeforeTheRunOfTheDay_logsSettledDaysUntrackedAndRecentOnesTracked() =
        fixture.runConnectedTest {
            fixture.addMeat()
            val batch = fixture.stashService.observeBatches().first().single().id

            fixture.service.checkBatch(
                batch,
                grams(300.0),
                isThrownAway = false,
                on15th,
                isTracked = true,
            )

            val (old, recent) = fixture.logged().partition { it.day < 8 }
            assertEquals(listOf(5, 6, 7), old.map { it.day })
            assertEquals((8..14).toList(), recent.map { it.day })
            assertEquals<List<FoodSnapshotId?>>(
                List(3) { meat.id },
                old.map { assertIs<FoodSnapshotId.Anonymous>(it.snapshot.id).trackedId },
            )
            assertEquals<List<FoodSnapshotId>>(List(7) { meat.id }, recent.map { it.snapshot.id })
        }

    @Test
    fun settledDaysLogged_everyDayHasTheSameCaloriesAsBefore() = fixture.runConnectedTest {
        fixture.addMeat()
        listOf(6, 11).forEach { day ->
            fixture.service.skip(fixture.portions().filter { it.date.day == day })
        }
        val before = fixture.kilocaloriesByDay()
        assertEquals(17, before.keys.max())

        fixture.service.logSettledDays(on15th)
        testScheduler.runCurrent()

        assertEquals(listOf(5, 7), fixture.logged().map { it.day })
        assertEquals(before, fixture.kilocaloriesByDay())
    }

    @Test
    fun runTwiceAtOnce_logsEachDayOnceInOneWrite() = fixture.runConnectedTest {
        fixture.addMeat()
        eventStore.writes.clear()

        repeat(2) { launch { fixture.service.logSettledDays(on15th) } }
        testScheduler.advanceUntilIdle()

        assertEquals(listOf(5, 6, 7), fixture.logged().map { it.day })
        assertEquals(1, eventStore.writes.count { it.isNotEmpty() })
    }

    @Test
    fun appKilledRightAfterTheWrite_logsNothingTwice() = fixture.runConnectedTest {
        fixture.addMeat()
        val before = fixture.kilocaloriesByDay()
        eventStore.isKilledAfterWrite = true
        assertFailsWith<IllegalStateException> { fixture.service.logSettledDays(on15th) }

        val reopened = fixture.reopened()
        with(reopened) { connectDiary() }
        reopened.service.logSettledDays(on15th)
        testScheduler.runCurrent()

        assertEquals(listOf(5, 6, 7), fixture.logged().map { it.day })
        assertEquals(before, reopened.kilocaloriesByDay())
    }

    @Test
    fun entryOfASettledDayDeleted_spreadsItsFoodOverTheDaysThatAreNotSettled() =
        fixture.runConnectedTest {
            fixture.addMeat()
            fixture.service.logSettledDays(on15th)
            testScheduler.runCurrent()

            val id = fixture.logged().first().diaryEntryId
            fixture.diaryService.handle(id, FoodDiaryEntryCommand.Update { null })
            testScheduler.runCurrent()
            fixture.service.logSettledDays(on15th)

            // The 1100 g that are not logged, for the 10 dinners from the 8th on.
            assertEquals(
                (8..17).map { it to 110 },
                fixture.portions().map { it.date.day to it.food.grams.roundToInt() },
            )
            assertEquals(3, fixture.logged().size)
        }

    @Test
    fun entryFrom5YearsAgoHalved_staysAsTheUserMadeIt() = fixture.runConnectedTest {
        fixture.addMeat()
        val fiveYearsLater = instant("2031-01-06T08:00")
        fixture.service.logSettledDays(fiveYearsLater)
        testScheduler.runCurrent()
        val id = fixture.logged().first().diaryEntryId
        val halved = grams(50.0)

        fixture.diaryService.handle(
            id,
            FoodDiaryEntryCommand.Update {
                it.copy(snapshot = it.snapshot.copy(quantity = halved))
            },
        )
        testScheduler.runCurrent()
        fixture.service.logSettledDays(fiveYearsLater + 1.days)
        testScheduler.runCurrent()

        assertEquals(halved, fixture.diaryService.observe(id).first()?.snapshot?.quantity)
        assertEquals((5..17).toList(), fixture.logged().map { it.day })
    }

    @Test
    fun planningOfAnotherBatchFailed_stillLogsTheOneWithAUsePlan() = fixture.runConnectedTest {
        fixture.add(salad, addedAt = mondayAt12)
        fixture.stashService.addFoods(listOf(meat), stashId = null, addedAt = mondayAt12)

        fixture.service.logSettledDays(mondayAt12 + 8.days)
        testScheduler.runCurrent()

        assertEquals(
            listOf(5 to salad.quantity),
            fixture.logged().map { it.day to it.snapshot.quantity },
        )
        assertEquals(
            listOf(meat.id),
            fixture.stashService.observeBatches().first().map { it.snapshot.id },
        )
    }

    @Test
    fun withoutAProfileOrMeals_doesNothing() = runTest {
        fixture.service.logSettledDays(on15th)

        assertEquals(emptyList(), eventStore.writes.flatten())
    }

    /** 13 dinners from the 5th to the 17th. */
    private suspend fun EatingFixture.addMeat() =
        service.addFoods(
            listOf(Purchase(meat, ChosenPlan(UsePeriod.Days(13), setOf(dinner.id)), ChosenPlan())),
            stashId = null,
            mondayAt12,
        )

    /** The logged and the assumed food of each day that has any. */
    private suspend fun EatingFixture.kilocaloriesByDay(): Map<Int, Int> {
        val assumed = portions().map { it.date.day to it.food.kilocalories }
        val eaten = logged().map { it.day to it.snapshot.kilocalories }
        return (assumed + eaten).groupBy({ it.first }, { it.second }).mapValues {
            it.value.sum().roundToInt()
        }
    }
}
