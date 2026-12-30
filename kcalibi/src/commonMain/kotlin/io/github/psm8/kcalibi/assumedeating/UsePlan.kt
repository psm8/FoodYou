@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.domain.BatchId
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Makes a batch count as eaten from [start] to the end of [lastDay], or in one meal when that is
 * null. [start] is the time on the clock where the user was, so that food stays on its day when the
 * user travels, as logged food does.
 *
 * [suitedMeals] can contain deleted meals. [isDayOfPurchase] tells whether the food was bought on
 * the day of [start]. It is not worked out later, because that day depends on where the user was.
 *
 * [loggedMeals] are meals on the day of [start] that get nothing more, because a leftover check
 * logged food for them before they were over.
 *
 * Everything assumed for the days before [loggedBefore] is in the diary, so nothing is assumed
 * there again. It is the same in all plans of a batch.
 *
 * [usedInDishes] is what dishes used from the batch while this plan was the current one, oldest
 * first.
 */
data class UsePlan(
    val start: LocalDateTime,
    val lastDay: LocalDate?,
    val suitedMeals: Set<MealId>,
    val isDayOfPurchase: Boolean,
    val loggedMeals: Set<MealId> = emptySet(),
    val loggedBefore: LocalDate? = null,
    val usedInDishes: List<UsedInDish> = emptyList(),
)

/** What a dish used of the batch at [at]. */
data class UsedInDish(val at: LocalDateTime, val grams: Double)

sealed interface UsePlanCommand {
    /**
     * Gives a batch its first use plan or changes it. What the [choice] leaves open stays as it is
     * in the current plan.
     */
    data class SetPlan(
        val batchId: BatchId,
        val addedAt: Instant,
        val at: Instant,
        val timeZone: TimeZone,
        val choice: ChosenPlan,
    ) : UsePlanCommand

    /**
     * Spreads what a leftover check found from [at] on, to the last day the batch already has.
     * [loggedMealId] is the current meal when the check logged food for it.
     */
    data class Restart(
        val batchId: BatchId,
        val at: Instant,
        val timeZone: TimeZone,
        val loggedMealId: MealId?,
    ) : UsePlanCommand

    /** Says that a dish used [weight] of the batch. The use plan of the rest goes on. */
    data class UseInDish(
        val batchId: BatchId,
        val at: Instant,
        val timeZone: TimeZone,
        val weight: Weight,
    ) : UsePlanCommand

    /** Says that the diary has everything assumed on the days [before] this one. */
    data class LogSettledDays(val batchId: BatchId, val before: LocalDate) : UsePlanCommand
}

/** The use plans a batch has had, oldest first. Past meals still follow the earlier ones. */
typealias UsePlans = List<UsePlan>

fun UsePlans.decide(command: UsePlanCommand): List<UsePlanEvent> =
    when (command) {
        is UsePlanCommand.SetPlan -> setPlan(command)
        is UsePlanCommand.Restart -> restart(command)
        is UsePlanCommand.UseInDish -> useInDish(command)
        is UsePlanCommand.LogSettledDays -> logSettledDays(command)
    }

private fun UsePlans.setPlan(command: UsePlanCommand.SetPlan): List<UsePlanEvent> {
    val now = command.at.toLocalDateTime(command.timeZone)
    val (period, suitedMeals) = command.choice
    val current = lastOrNull()
    if (current == null) {
        val dayOfPurchase = command.addedAt.toLocalDateTime(command.timeZone).date
        val plan =
            UsePlan(
                start = now,
                lastDay = (period ?: defaultUsePeriod).lastDayFrom(now.date),
                suitedMeals = suitedMeals.orEmpty(),
                isDayOfPurchase = now.date == dayOfPurchase,
            )
        return listOf(plan.toEvent(command.batchId))
    }

    // After travelling west the clock can show less than when the current plan started.
    val start = maxOf(now, current.start)
    val lastDay = if (period == null) current.lastDay else period.lastDayFrom(start.date)
    val changed = current.copy(lastDay = lastDay, suitedMeals = suitedMeals ?: current.suitedMeals)
    if (changed == current) return emptyList()

    // Until a day has passed, the food counts as if its first plan had been like this.
    val isFirstDay = start.date == first().start.date
    val plan = if (isFirstDay) changed else changed.copy(start = start, isDayOfPurchase = false)
    return listOf(plan.toEvent(command.batchId))
}

private fun UsePlans.restart(command: UsePlanCommand.Restart): List<UsePlanEvent> {
    val current = lastOrNull() ?: return emptyList()
    // As for a changed plan.
    val start = maxOf(command.at.toLocalDateTime(command.timeZone), current.start)
    // A later check on the same day must not count the rest in these meals again.
    val alreadyLogged = if (start.date == current.start.date) current.loggedMeals else emptySet()
    val loggedMeals = alreadyLogged + listOfNotNull(command.loggedMealId)
    val event = UsePlanRestartedEvent(command.batchId, start, loggedMeals)
    return if (apply(event) == this) emptyList() else listOf(event)
}

private fun UsePlans.useInDish(command: UsePlanCommand.UseInDish): List<UsePlanEvent> {
    val current = lastOrNull() ?: return emptyList()
    // As for a changed plan.
    val at = maxOf(command.at.toLocalDateTime(command.timeZone), current.start)
    return listOf(UsedInDishEvent(command.batchId, at, command.weight.grams))
}

private fun UsePlans.logSettledDays(command: UsePlanCommand.LogSettledDays): List<UsePlanEvent> {
    val first = firstOrNull() ?: return emptyList()
    val firstAssumedDay = maxOf(first.start.date, first.loggedBefore ?: first.start.date)
    return if (command.before <= firstAssumedDay) emptyList()
    else listOf(SettledDaysLoggedEvent(command.batchId, command.before))
}

private fun UsePlan.toEvent(batchId: BatchId) =
    UsePlanSetEvent(batchId, start, lastDay, suitedMeals, isDayOfPurchase)

fun UsePlans.apply(event: UsePlanEvent): UsePlans =
    when (event) {
        is UsePlanSetEvent -> {
            val first = firstOrNull()
            val plan =
                UsePlan(
                    event.start,
                    event.lastDay,
                    event.suitedMeals,
                    event.isDayOfPurchase,
                    loggedBefore = first?.loggedBefore,
                )
            if (first?.start?.date == event.start.date)
                listOf(
                    plan.copy(
                        loggedMeals = first.loggedMeals,
                        usedInDishes = first.usedInDishes,
                    )
                )
            else this + plan
        }

        is UsePlanRestartedEvent ->
            takeLast(1).map {
                it.copy(
                    start = event.start,
                    isDayOfPurchase = false,
                    loggedMeals = event.loggedMeals,
                    usedInDishes = emptyList(),
                )
            }

        is UsedInDishEvent -> {
            val current = last()
            val usedInDishes = current.usedInDishes + UsedInDish(event.at, event.grams)
            dropLast(1) + current.copy(usedInDishes = usedInDishes)
        }

        is SettledDaysLoggedEvent -> map { it.copy(loggedBefore = event.before) }
    }

fun Iterable<UsePlanEvent>.toUsePlans(): UsePlans =
    fold(emptyList()) { plans, event -> plans.apply(event) }

val usePlanDecider =
    Decider<UsePlanCommand, UsePlanEvent, UsePlans>(
        decide = { command, state -> state.decide(command) },
        evolve = { state, event -> state.apply(event) },
        initialState = emptyList(),
    )
