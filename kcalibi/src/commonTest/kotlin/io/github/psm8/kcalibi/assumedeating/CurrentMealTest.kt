package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

class CurrentMealTest {
    @Test
    fun observedAfterLunch_isLunchUntilDinnerIsNearer() {
        val breakfast = meal("Breakfast", from = 7, until = 9)
        val lunch = meal("Lunch", from = 12, until = 14)
        val dinner = meal("Dinner", from = 18, until = 20)

        val observed =
            MealPlan(listOf(breakfast, lunch, dinner))
                .observeAt("2026-01-10T13:00", "2026-01-10T15:55", "2026-01-10T16:05")

        assertEquals(listOf(lunch, dinner), observed.map { it.meal })
    }

    @Test
    fun observedOvernight_isTheMealOfTheNewDay() {
        val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)

        assertEquals(
            listOf(
                MealOnDay(LocalDate(2026, 1, 10), snacks),
                MealOnDay(LocalDate(2026, 1, 11), snacks),
            ),
            MealPlan(listOf(snacks)).observeAt("2026-01-10T23:59", "2026-01-11T00:00"),
        )
    }

    /** What is observed when the clock shows these [times], one a minute after the other. */
    private fun MealPlan.observeAt(vararg times: String): List<MealOnDay> {
        val observed = mutableListOf<MealOnDay>()
        runTest {
            var now = instant(times.first())
            val clock = testClock { now }
            backgroundScope.launch { observeCurrentMeal(clock).collect { observed += it } }
            delay(1.seconds)

            times.drop(1).forEach {
                now = instant(it)
                delay(1.minutes)
            }
        }
        return observed
    }
}
