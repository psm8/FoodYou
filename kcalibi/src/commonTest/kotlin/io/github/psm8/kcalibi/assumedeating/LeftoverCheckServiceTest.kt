package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCreatedEntryEvent
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.minutes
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

class LeftoverCheckServiceTest {
    private val breakfast = meal("Breakfast", from = 7, until = 10)
    private val dinner = meal("Dinner", from = 16, until = 19)
    private val fixture = EatingFixture(breakfast, dinner)
    private val eventStore = fixture.eventStore

    private val mondayAt8 = instant("2026-01-05T08:00")
    private val wednesdayAt9 = instant("2026-01-07T09:00")

    private val pancakes = food("Pancakes", servings(10.0))
    private val forBreakfast = ChosenPlan(UsePeriod.Days(7), setOf(breakfast.id))

    @Test
    fun twoOfFiveFoodsChecked_areSavedInOneWriteAndTheOthersStayAsTheyWere() = runCheckTest {
        val foods = List(5) { food("Food $it", servings(10.0)) }
        fixture.add(forBreakfast, *foods.toTypedArray())
        val before = fixture.portions()
        eventStore.writes.clear()

        fixture.service.checkFoods(
            listOf(check(foods[1], left = 4.0), check(foods[3], left = 10.0)),
            wednesdayAt9,
            isTracked = true,
        )
        testScheduler.runCurrent()

        // The stash follows the new entries, but has nothing to change.
        assertEquals(1, eventStore.writes.count { it.isNotEmpty() })
        assertEquals(listOf(10.0, 4.0, 10.0, 10.0, 10.0), fixture.servingsLeft())
        val untouched = setOf(foods[0].id, foods[2].id, foods[4].id)
        assertEquals(
            before.filter { it.food.id in untouched },
            fixture.portions().filter { it.food.id in untouched },
        )
        assertEquals(
            listOf(
                Triple(5, breakfast.id, foods[1].copy(quantity = servings(3.0))),
                Triple(6, breakfast.id, foods[1].copy(quantity = servings(3.0))),
            ),
            logged().map { Triple(it.day, it.mealId, it.snapshot) },
        )
        assertEquals(setOf(setOf(fixture.first.id)), logged().map { it.profileIds }.toSet())
    }

    @Test
    fun appKilledRightAfterTheCheckWasStored_repeatingItLogsNothingTwice() = runCheckTest {
        fixture.add(forBreakfast, pancakes)
        val check = listOf(check(pancakes, left = 4.0))
        eventStore.isKilledAfterWrite = true
        assertFailsWith<IllegalStateException> {
            fixture.service.checkFoods(check, wednesdayAt9, isTracked = true)
        }

        val reopened = fixture.reopened()
        with(reopened) { connectDiary() }
        reopened.service.checkFoods(check, wednesdayAt9 + 1.minutes, isTracked = true)
        testScheduler.runCurrent()

        assertEquals(listOf(5, 6), logged().map { it.day })
        assertEquals(listOf(4.0), reopened.servingsLeft())
        assertEquals(200.0, reopened.portions().sumOf { it.food.grams }, 0.01)
    }

    @Test
    fun sameListSavedTwiceAtOnce_logsTheFoodOnce() = runCheckTest {
        fixture.add(forBreakfast, pancakes)

        repeat(2) {
            launch {
                fixture.service.checkFoods(
                    listOf(check(pancakes, left = 4.0)),
                    wednesdayAt9,
                    isTracked = true,
                )
            }
        }
        testScheduler.advanceUntilIdle()

        assertEquals(2, logged().size)
        assertEquals(listOf(4.0), fixture.servingsLeft())
    }

    @Test
    fun foodUsedUpBeforeTheListIsSaved_doesNotStopTheOthers() = runCheckTest {
        val rice = food("Rice", servings(2.0))
        fixture.add(forBreakfast, pancakes, rice)
        val everything = check(rice, FoodLeft.Nothing)
        fixture.service.checkFoods(listOf(everything), wednesdayAt9, isTracked = true)
        val before = logged().size

        fixture.service.checkFoods(
            listOf(everything, check(pancakes, left = 4.0)),
            wednesdayAt9,
            isTracked = true,
        )

        assertEquals(before + 2, logged().size)
        assertEquals(listOf(4.0), fixture.servingsLeft())
    }

    @Test
    fun foodInAnotherStash_isNotCompared() = runCheckTest {
        val work = StashId()
        fixture.add(forBreakfast, pancakes)
        fixture.stashService.handle(StashListCommand.Create(work, "Work"))
        fixture.service.addFoods(
            listOf(Purchase(pancakes, forBreakfast, ChosenPlan())),
            work,
            mondayAt8,
        )

        fixture.service.checkFoods(
            listOf(check(pancakes, left = 4.0).copy(stashId = work)),
            wednesdayAt9,
            isTracked = true,
        )

        val left =
            fixture.stashService.observeBatches().first().associate {
                it.stashId to it.amountLeft
            }
        assertEquals(mapOf(home() to servings(10.0), work to servings(4.0)), left)
    }

    @Test
    fun skipOfAMealThatIsNotOver_staysAfterTheCheck() = runCheckTest {
        fixture.add(forBreakfast, pancakes)
        val wednesday = LocalDate(2026, 1, 7)
        fixture.service.skip(fixture.portions().filter { it.date == wednesday })

        fixture.service.checkFoods(
            listOf(check(pancakes, FoodLeft.Everything)),
            wednesdayAt9,
            isTracked = true,
        )

        // 4 breakfasts from Thursday to Sunday.
        assertEquals(
            List(4) { 8 + it to 125 },
            fixture.portions().map { it.date.day to it.food.grams.roundToInt() },
        )
    }

    @Test
    fun newerBatchCorrectedAsEaten_isLoggedOverPastMealsAndTheOlderOneStays() = runCheckTest {
        fixture.add(forBreakfast, pancakes)
        fixture.add(forBreakfast, pancakes)
        val newer = fixture.stashService.observeBatches().first().last().id

        fixture.service.checkBatch(
            newer,
            servings(4.0),
            isThrownAway = false,
            wednesdayAt9,
            isTracked = true,
        )
        testScheduler.runCurrent()

        assertEquals(listOf(10.0, 4.0), fixture.servingsLeft())
        assertEquals(listOf(5, 6), logged().map { it.day })
    }

    @Test
    fun notTracked_logsAnUntrackedCopy() = runCheckTest {
        fixture.add(forBreakfast, pancakes)

        fixture.service.checkFoods(
            listOf(check(pancakes, left = 4.0)),
            wednesdayAt9,
            isTracked = false,
        )
        testScheduler.runCurrent()

        val ids = logged().map { assertIs<FoodSnapshotId.Anonymous>(it.snapshot.id).trackedId }
        assertEquals<List<FoodSnapshotId?>>(List(2) { pancakes.id }, ids)
        assertEquals(listOf(4.0), fixture.servingsLeft())
    }

    private suspend fun EatingFixture.add(
        choice: ChosenPlan,
        vararg foods: MeasuredFoodSnapshot,
    ) = service.addFoods(foods.map { Purchase(it, choice, ChosenPlan()) }, null, mondayAt8)

    private suspend fun check(food: MeasuredFoodSnapshot, left: Double) =
        check(food, FoodLeft.Amount(servings(left)))

    private suspend fun check(food: MeasuredFoodSnapshot, left: FoodLeft) =
        FoodCheck(home(), food.id, left, isThrownAway = false)

    private suspend fun home() = fixture.stashService.observeStashes().first().first().id

    private suspend fun EatingFixture.servingsLeft() =
        stashService.observeBatches().first().map { batch ->
            batch.snapshot.copy(quantity = batch.amountLeft).grams / 50
        }

    private suspend fun EatingFixture.portions() =
        (1..31).flatMap {
            service.observePortions(fixture.first.id, LocalDate(2026, 1, it)).first()
        }

    private fun logged() =
        eventStore.writes.flatten().filterIsInstance<FoodDiaryEntryCreatedEntryEvent>()

    private val FoodDiaryEntryCreatedEntryEvent.day: Int
        get() = entryTimestamp.toLocalDateTime(TimeZone.currentSystemDefault()).day

    private fun instant(time: String): Instant =
        LocalDateTime.parse(time).toInstant(TimeZone.currentSystemDefault())

    private fun runCheckTest(block: suspend TestScope.() -> Unit) = runTest {
        fixture.setUp()
        with(fixture) { connectDiary() }
        block()
    }
}
