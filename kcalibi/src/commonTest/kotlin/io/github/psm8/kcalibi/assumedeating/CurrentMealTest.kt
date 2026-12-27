package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

class CurrentMealTest {
    private val breakfast = meal("Breakfast", from = 7, until = 9)
    private val lunch = meal("Lunch", from = 12, until = 14)
    private val dinner = meal("Dinner", from = 18, until = 20)
    private val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)

    @Test
    fun observedAfterLunch_isLunchUntilDinnerIsNearer() {
        val meals = observeAt("2026-01-10T13:00", "2026-01-10T15:55", "2026-01-10T16:05")

        assertEquals(listOf(lunch, dinner), meals.map { it.meal })
    }

    @Test
    fun observedOvernight_isTheMealOfTheNewDay() {
        val today = LocalDate(2026, 1, 10)
        val tomorrow = LocalDate(2026, 1, 11)

        assertEquals(
            listOf(MealOnDay(today, snacks), MealOnDay(tomorrow, snacks)),
            observeAt("2026-01-10T23:59", "2026-01-11T00:00", plan = MealPlan(listOf(snacks))),
        )
        // The phone slept from dinner until breakfast.
        assertEquals(
            listOf(MealOnDay(today, dinner), MealOnDay(tomorrow, breakfast)),
            observeAt("2026-01-10T19:00", "2026-01-11T08:00"),
        )
    }

    /** What is observed when the clock shows these [times], one a minute after the other. */
    private fun observeAt(
        vararg times: String,
        plan: MealPlan = MealPlan(listOf(breakfast, lunch, dinner)),
    ): List<MealOnDay> {
        val observed = mutableListOf<MealOnDay>()
        runTest {
            var now = instant(times.first())
            val clock =
                object : Clock {
                    override fun now() = now
                }
            backgroundScope.launch { plan.observeCurrentMeal(clock).collect { observed += it } }
            delay(1.seconds)

            times.drop(1).forEach {
                now = instant(it)
                delay(1.minutes)
            }
        }
        return observed
    }
}
