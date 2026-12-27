@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import com.maksimowiczm.foodyou.mealplan.domain.isInside
import com.maksimowiczm.foodyou.mealplan.domain.mealAt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

/** The meals food can be assumed for. [otherFoodMeal] gets the food without suited meals. */
data class AssumedMeals(val mealPlan: MealPlan, val otherFoodMeal: Meal? = null)

internal data class MealOnDay(val date: LocalDate, val meal: Meal) {
    fun isOverAt(time: LocalDateTime): Boolean =
        date < time.date || date == time.date && meal.isOverAt(time.time)
}

/** Whether the meal is over at [time] on the same day. */
internal fun Meal.isOverAt(time: LocalTime): Boolean = lastSecond < time.toSecondOfDay()

/**
 * The [meals] a plan offers its food to, in order and without an end. The first [count] share it.
 * The ones after them get only what was skipped.
 */
internal data class PlannedMeals(val meals: Sequence<MealOnDay>, val count: Int)

/**
 * On the day of purchase the meals include the one the diary offers at that time, even if it has
 * just ended, and the last suited one when all are over.
 *
 * A single meal is chosen by the clock and can end after others that are still to come, as an
 * all-day meal does. Those follow it, so that food skipped in it stays on that day.
 */
internal fun AssumedMeals.mealsOf(plan: UsePlan): PlannedMeals {
    val firstDay = plan.start.date
    val time = plan.start.time
    val current = mealPlan.mealAt(time)
    val suited = suiting(plan.suitedMeals)

    val coming = suited.filterNot { it.isOverAt(time) }
    val today =
        if (plan.isDayOfPurchase)
            suited.filter { it == current || it in coming }.ifEmpty { listOf(suited.last()) }
        else coming
    val nextDays = suited.onDaysAfter(firstDay)

    if (plan.lastDay != null) {
        val count = today.size + nextDays.takeWhile { it.date <= plan.lastDay }.count()
        // Without any when a plan that ends today is changed after its last meal.
        return PlannedMeals(today.on(firstDay) + nextDays, count.coerceAtLeast(1))
    }

    val chosen = today.find { it == current } ?: today.find { time in it } ?: today.firstOrNull()
    val chosenFirst = listOfNotNull(chosen) + today.filterNot { it == chosen }
    return PlannedMeals(chosenFirst.on(firstDay) + nextDays, count = 1)
}

private fun List<Meal>.on(date: LocalDate): Sequence<MealOnDay> =
    asSequence().map { MealOnDay(date, it) }

private fun List<Meal>.onDaysAfter(date: LocalDate): Sequence<MealOnDay> =
    generateSequence(date.nextDay()) { it.nextDay() }.flatMap { on(it) }

/** In the order they end. */
private fun AssumedMeals.suiting(suitedMeals: Set<MealId>): List<Meal> =
    mealPlan.meals
        .filter { it.id in suitedMeals }
        .ifEmpty { otherFoodMeal?.let(::listOf) ?: mealPlan.meals }
        .sortedBy { it.lastSecond }

private const val SECONDS_PER_DAY = 24 * 60 * 60

/**
 * A meal that runs past midnight lasts until midnight here: what is eaten after that belongs to the
 * next day, as in the diary.
 */
private val Meal.lastSecond: Int
    get() =
        when (val window = timeWindow) {
            Meal.TimeWindow.AllDay -> SECONDS_PER_DAY
            is Meal.TimeWindow.Range ->
                if (window.end < window.start) SECONDS_PER_DAY else window.end.toSecondOfDay()
        }

private operator fun Meal.contains(time: LocalTime): Boolean =
    when (val window = timeWindow) {
        Meal.TimeWindow.AllDay -> true
        is Meal.TimeWindow.Range -> window.isInside(time)
    }

private fun LocalDate.nextDay(): LocalDate = plus(1, DateTimeUnit.DAY)
