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

data class MealOnDay(val date: LocalDate, val meal: Meal) {
    internal fun isOverAt(time: LocalDateTime): Boolean =
        date < time.date || date == time.date && meal.isOverAt(time.time)
}

/** Whether the meal is over at [time] on the same day. */
internal fun Meal.isOverAt(time: LocalTime): Boolean = lastSecond < time.toSecondOfDay()

/**
 * The [meals] a plan offers its food to, in order and without an end. The first [count] share it.
 * The ones after them get only what was skipped.
 */
internal data class MealOrder(val meals: Sequence<MealOnDay>, val count: Int)

/**
 * On the day of purchase the meals include the one the diary offers at that time, even if it has
 * just ended, and the last suited one when all are over.
 *
 * A single meal is chosen by the clock and can end after others that are still to come, as an
 * all-day meal does. Those follow it, so that food skipped in it stays on that day.
 */
internal fun AssumedMeals.mealsOf(plan: UsePlan): MealOrder {
    val firstDay = plan.start.date
    val time = plan.start.time
    val current = mealPlan.mealAt(time)
    val suited = suiting(plan.suitedMeals)

    val coming = suited.filterNot { it.isOverAt(time) || it.id in plan.loggedMeals }
    val today =
        if (plan.isDayOfPurchase)
            suited.filter { it == current || it in coming }.ifEmpty { listOf(suited.last()) }
        else coming
    val nextDays = suited.onDaysAfter(firstDay)

    if (plan.lastDay != null) {
        val order = today.on(firstDay) + nextDays
        // The count is 0 when the plan ends before its next meal.
        val count = order.takeWhile { it.date <= plan.lastDay }.count()
        return MealOrder(order, count.coerceAtLeast(1))
    }

    // When a check logged food for the current meal, the rest goes to the next one to end, not to
    // another that also lasts now, such as an all-day one.
    val chosen = if (current.id in plan.loggedMeals) null else today.currentAt(time, current)
    val chosenFirst = listOfNotNull(chosen) + today.filterNot { it == chosen }
    return MealOrder(chosenFirst.on(firstDay) + nextDays, count = 1)
}

/**
 * The meals from [firstDay] on that were over at [time] and suited the food when they ended. They
 * follow each of the [usePlans] until the next one, also after its last day.
 */
internal fun AssumedMeals.endedMeals(
    usePlans: UsePlans,
    firstDay: LocalDate,
    time: LocalDateTime,
): List<MealOnDay> = usePlans.flatMapIndexed { index, plan ->
    val end = usePlans.getOrNull(index + 1)?.start ?: time
    // A meal that got its food before it was over can have got more since.
    mealsOf(plan.copy(loggedMeals = emptySet()))
        .meals
        .takeWhile { it.date <= end.date }
        .filter { it.date >= firstDay && it.isOverAt(end) }
        .toList()
}

/** The suited meal at [time], or the one the diary offers when none suits. */
internal fun AssumedMeals.suitedMealAt(usePlans: UsePlans, time: LocalTime): Meal {
    val current = mealPlan.mealAt(time)
    val plan = usePlans.lastOrNull() ?: return current
    return suiting(plan.suitedMeals).currentAt(time, current) ?: current
}

/** [current], or another of these meals that lasts at [time] when it is not one of them. */
private fun List<Meal>.currentAt(time: LocalTime, current: Meal): Meal? =
    find { it == current } ?: find { time in it }

private fun List<Meal>.on(date: LocalDate): Sequence<MealOnDay> =
    asSequence().map { MealOnDay(date, it) }

private fun List<Meal>.onDaysAfter(date: LocalDate): Sequence<MealOnDay> =
    generateSequence(date.nextDay()) { it.nextDay() }.flatMap { on(it) }

/** In the order they end, an all-day meal after one that lasts until midnight. */
private fun AssumedMeals.suiting(suitedMeals: Set<MealId>): List<Meal> =
    mealPlan.meals
        .filter { it.id in suitedMeals }
        .ifEmpty { otherFoodMeal?.let(::listOf) ?: mealPlan.meals }
        .sortedWith(compareBy({ it.lastSecond }, { it.timeWindow == Meal.TimeWindow.AllDay }))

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
