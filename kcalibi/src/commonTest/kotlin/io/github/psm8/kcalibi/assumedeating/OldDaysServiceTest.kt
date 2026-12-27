package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCreatedEntryEvent
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

class OldDaysServiceTest {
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
        runOldDaysTest {
            fixture.add(salad, addedAt = mondayAt12)

            fixture.service.logOldDays(mondayAt12 + 8.days)
            testScheduler.runCurrent()

            val entry = logged().single()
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
    fun oldDaysLogged_everyDayHasTheSameCaloriesAsBefore() = runOldDaysTest {
        fixture.addMeat()
        listOf(6, 11).forEach { day ->
            fixture.service.skip(fixture.portions().filter { it.date.day == day })
        }
        val before = fixture.kilocaloriesByDay()
        assertEquals(17, before.keys.max())

        fixture.service.logOldDays(on15th)
        testScheduler.runCurrent()

        assertEquals(listOf(5, 7), logged().map { it.day })
        assertEquals(before, fixture.kilocaloriesByDay())
    }

    @Test
    fun runTwiceAtOnce_logsEachDayOnceInOneWrite() = runOldDaysTest {
        fixture.addMeat()
        eventStore.writes.clear()

        repeat(2) { launch { fixture.service.logOldDays(on15th) } }
        testScheduler.advanceUntilIdle()

        assertEquals(listOf(5, 6, 7), logged().map { it.day })
        assertEquals(1, eventStore.writes.count { it.isNotEmpty() })
    }

    @Test
    fun appKilledRightAfterTheWrite_logsNothingTwice() = runOldDaysTest {
        fixture.addMeat()
        val before = fixture.kilocaloriesByDay()
        eventStore.isKilledAfterWrite = true
        assertFailsWith<IllegalStateException> { fixture.service.logOldDays(on15th) }

        val reopened = fixture.reopened()
        with(reopened) { connectDiary() }
        reopened.service.logOldDays(on15th)
        testScheduler.runCurrent()

        assertEquals(listOf(5, 6, 7), logged().map { it.day })
        assertEquals(before, reopened.kilocaloriesByDay())
    }

    @Test
    fun entryOfAnOldDayDeleted_spreadsItsFoodOverTheDaysThatAreNotOld() = runOldDaysTest {
        fixture.addMeat()
        fixture.service.logOldDays(on15th)
        testScheduler.runCurrent()

        val id = logged().first().diaryEntryId
        fixture.diaryService.handle(id, FoodDiaryEntryCommand.Update { null })
        testScheduler.runCurrent()
        fixture.service.logOldDays(on15th)

        // The 1100 g that are not logged, for the 10 dinners from the 8th on.
        assertEquals(
            (8..17).map { it to 110 },
            fixture.portions().map { it.date.day to it.food.grams.roundToInt() },
        )
        assertEquals(3, logged().size)
    }

    @Test
    fun entryOfAnOldDayHalved_staysAsTheUserMadeIt() = runOldDaysTest {
        fixture.addMeat()
        fixture.service.logOldDays(on15th)
        testScheduler.runCurrent()
        val id = logged().first().diaryEntryId
        val halved = grams(50.0)

        fixture.diaryService.handle(
            id,
            FoodDiaryEntryCommand.Update {
                it.copy(snapshot = it.snapshot.copy(quantity = halved))
            },
        )
        testScheduler.runCurrent()
        fixture.service.logOldDays(on15th + 1.days)
        testScheduler.runCurrent()

        assertEquals(halved, fixture.diaryService.observe(id).first()?.snapshot?.quantity)
        assertEquals(listOf(5, 6, 7, 8), logged().map { it.day })
    }

    @Test
    fun withoutAProfileOrMeals_doesNothing() = runTest {
        fixture.service.logOldDays(on15th)

        assertEquals(emptyList(), eventStore.writes.flatten())
    }

    /** 13 dinners from the 5th to the 17th. */
    private suspend fun EatingFixture.addMeat() =
        service.addFoods(
            listOf(Purchase(meat, UseChoice(UsePeriod.Days(13), setOf(dinner.id)), UseChoice())),
            stashId = null,
            mondayAt12,
        )

    private suspend fun EatingFixture.portions() =
        (1..31).flatMap {
            service.observePortions(fixture.first.id, LocalDate(2026, 1, it)).first()
        }

    /** The logged and the assumed food of each day that has any. */
    private suspend fun EatingFixture.kilocaloriesByDay(): Map<Int, Int> {
        val assumed = portions().map { it.date.day to it.food.kilocalories }
        val eaten = logged().map { it.day to it.snapshot.kilocalories }
        return (assumed + eaten).groupBy({ it.first }, { it.second }).mapValues { (_, kilocalories)
            ->
            kilocalories.sum().roundToInt()
        }
    }

    private fun logged() =
        eventStore.writes.flatten().filterIsInstance<FoodDiaryEntryCreatedEntryEvent>()

    private val FoodDiaryEntryCreatedEntryEvent.day: Int
        get() = entryTimestamp.toLocalDateTime(TimeZone.currentSystemDefault()).day

    private val MeasuredFoodSnapshot.kilocalories: Double
        get() = checkNotNull(measuredNutritionFacts.energy.value).kilocalories

    private fun instant(time: String): Instant =
        LocalDateTime.parse(time).toInstant(TimeZone.currentSystemDefault())

    private fun runOldDaysTest(block: suspend TestScope.() -> Unit) = runTest {
        fixture.setUp()
        with(fixture) { connectDiary() }
        block()
    }
}
