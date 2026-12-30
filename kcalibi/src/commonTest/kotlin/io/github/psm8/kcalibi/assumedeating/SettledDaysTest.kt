package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

class SettledDaysTest {
    private val breakfast = meal("Breakfast", from = 7, until = 10)
    private val lunch = meal("Lunch", from = 12, until = 14)
    private val dinner = meal("Dinner", from = 16, until = 19)
    private val shelf = shelf()

    @Test
    fun saladAssumedForALunch8DaysAgo_isLoggedThereAndLeavesTheStash() {
        shelf.add(grams(300.0), "2026-01-05T12:30")

        shelf.logSettledDays("2026-01-13T00:00")

        assertEquals(listOf(5 to lunch to 300), shelf.logged())
        assertEquals(LocalDateTime.parse("2026-01-05T12:00"), shelf.logged.single().time)
        assertTrue(shelf.batches.single().batch.isClosed)
        assertEquals(emptyList(), shelf.portions())
    }

    @Test
    fun saladAssumedForALunch7DaysAgo_staysAssumed() {
        shelf.add(grams(300.0), "2026-01-05T12:30")

        shelf.logSettledDays("2026-01-12T23:59")

        assertEquals(emptyList(), shelf.logged())
        assertEquals(listOf(5 to lunch to 300), shelf.assumed())
    }

    @Test
    fun planChangedAndMealsSkippedOnBothSides_keepsEveryRecentAndComingPortion() {
        shelf.addMeatWithChanges()
        val before = shelf.assumed()
        assertEquals(
            listOf(5 to dinner to 100, 7 to dinner to 108, 8 to dinner to 108),
            before.take(3),
        )

        shelf.logSettledDays("2026-01-15T12:00")
        shelf.logSettledDays("2026-01-15T12:00")

        assertEquals(before.take(2), shelf.logged())
        assertEquals(before.drop(2), shelf.assumed())
    }

    @Test
    fun appNotOpenedForWeeks_endsLikeOpeningItEveryDay() {
        val daily = shelf().apply { addMeatWithChanges() }
        shelf.addMeatWithChanges()

        (15..30).forEach { daily.logSettledDays("2026-01-${it}T08:00") }
        shelf.logSettledDays("2026-01-30T08:00")

        assertEquals(daily.logged(), shelf.logged())
        assertEquals(daily.assumed(), shelf.assumed())
        assertEquals((5..22).toList() - listOf(6, 12), shelf.logged().map { it.first.first })
    }

    @Test
    fun afterACheck_logsOnlyWhatItLeftAssumed() {
        shelf.add(grams(1400.0), "2026-01-05T10:00", UsePeriod.Days(14), dinner)
        shelf.check("2026-01-08T12:00", FoodLeft.Amount(grams(1100.0)))
        val before = shelf.assumed()

        shelf.logSettledDays("2026-01-17T12:00")

        assertEquals((5..9).map { it to dinner to 100 }, shelf.logged())
        assertEquals(before.drop(2), shelf.assumed())
    }

    @Test
    fun skipOfASettledDayUndoneLater_bringsNothingBack() {
        shelf.add(grams(1000.0), "2026-01-05T10:00", UsePeriod.Days(10), dinner)
        shelf.skip(5 to dinner)
        val before = shelf.assumed()

        shelf.logSettledDays("2026-01-13T12:00")
        shelf.undoSkip(5 to dinner)

        assertEquals(emptyList(), shelf.logged())
        assertEquals(before, shelf.assumed())
    }

    @Test
    fun mealDeletedLater_movesNothingToASettledDay() {
        shelf.add(grams(800.0), "2026-01-05T06:00", UsePeriod.Days(8), breakfast, dinner)
        shelf.logSettledDays("2026-01-14T12:00")

        val left = AssumedMeals(MealPlan(listOf(lunch, dinner)))
        val portions =
            assumedPortions(
                shelf.batches.single(),
                left,
                LocalDate(2026, 1, 1)..LocalDate(2026, 2, 1),
            )

        // 600 g is not logged yet, for the dinners of the 7th to the 12th.
        assertEquals(
            (7..12).map { it to 100 },
            portions.map { it.date.day to it.food.grams.roundToInt() },
        )
    }

    @Test
    fun checkedAfterTravellingBackADay_logsNothingMoreOnASettledDay() {
        shelf.add(grams(1400.0), "2026-01-05T10:00", UsePeriod.Days(14), dinner)
        shelf.logSettledDays("2026-01-15T00:30")
        val old = shelf.logged()

        shelf.check("2026-01-14T17:30", FoodLeft.Amount(grams(400.0)))

        assertEquals((8..13).toList(), (shelf.logged() - old.toSet()).map { it.first.first })
    }

    @Test
    fun planChangedAfterAClockThatWasWeeksAheadIsCorrected_countsNoLoggedDayAgain() {
        shelf.add(grams(6000.0), "2026-01-05T10:00", UsePeriod.Days(60), dinner)
        shelf.logSettledDays("2026-02-20T12:00")

        shelf.changePlan("2026-01-10T12:00", ChosenPlan(suitedMeals = setOf(breakfast.id)))

        assertEquals(LocalDate(2026, 2, 13), shelf.portions().first().date)
    }

    private fun Shelf.addMeatWithChanges() {
        add(grams(1400.0), "2026-01-05T10:00", UsePeriod.Days(14), dinner)
        skip(6 to dinner)
        skip(12 to dinner)
        changePlan("2026-01-14T12:00", ChosenPlan(UsePeriod.Days(20), setOf(dinner.id)))
    }

    private fun shelf() = Shelf(AssumedMeals(MealPlan(listOf(breakfast, lunch, dinner))))

    private fun Shelf.logged() = logged.map {
        it.time.day to mealOf(it.mealId) to it.food.grams.roundToInt()
    }

    private fun Shelf.assumed(): List<Pair<Pair<Int, Meal>, Int>> =
        portions().map {
            it.date.day to mealOf(it.mealId) to it.food.grams.roundToInt()
        }
}
