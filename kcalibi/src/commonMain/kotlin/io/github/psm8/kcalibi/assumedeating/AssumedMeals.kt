@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import com.maksimowiczm.foodyou.mealplan.domain.isInside
import com.maksimowiczm.foodyou.mealplan.domain.mealAt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.plus

/** The meals food can be assumed for. [otherFoodMeal] gets the food without suited meals. */
data class AssumedMeals(val mealPlan: MealPlan, val otherFoodMeal: Meal? = null)

internal data class MealOnDay(val date: LocalDate, val meal: Meal)

/** Whether the meal is over at [time] on the same day. */
internal fun Meal.isOverAt(time: LocalTime): Boolean = lastSecond < time.toSecondOfDay()

/**
 * The meals a [plan] spreads food over, in order. On the day of purchase that includes the meal the
 * diary offers at that time, even if it has just ended, and the last suited one when all are over.
 */
internal fun AssumedMeals.mealsOf(plan: UsePlan, isDayOfPurchase: Boolean): List<MealOnDay> {
    val firstDay = plan.start.date
    val time = plan.start.time
    val current = mealPlan.mealAt(time)
    val suited = suiting(plan.suitedMeals)

    val coming = suited.filterNot { it.isOverAt(time) }
    val today =
        if (isDayOfPurchase)
            suited.filter { it == current || it in coming }.ifEmpty { listOf(suited.last()) }
        else coming

    if (plan.lastDay != null) {
        val nextDays =
            generateSequence(firstDay.nextDay()) { it.nextDay() }.takeWhile { it <= plan.lastDay }
        val meals =
            today.map { MealOnDay(firstDay, it) } +
                nextDays.flatMap { day -> suited.map { MealOnDay(day, it) } }
        // Empty when a plan that ends today is changed after its last meal.
        if (meals.isNotEmpty()) return meals
    }

    val next = today.find { it == current } ?: today.find { time in it } ?: today.firstOrNull()
    return listOf(
        if (next != null) MealOnDay(firstDay, next)
        else MealOnDay(firstDay.nextDay(), suited.first())
    )
}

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
