@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.Decider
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
 * [suitedMeals] can contain deleted meals.
 */
data class UsePlan(
    val start: LocalDateTime,
    val lastDay: LocalDate? = null,
    val suitedMeals: Set<MealId> = emptySet(),
)

sealed interface UsePlanCommand {
    /**
     * Gives a batch its first use plan or changes it. Without a [period], a change keeps the last
     * day and a first plan holds one meal.
     */
    data class SetPlan(
        val batchId: BatchId,
        val at: Instant,
        val timeZone: TimeZone,
        val period: UsePeriod?,
        val suitedMeals: Set<MealId>,
    ) : UsePlanCommand
}

/** The use plans a batch has had, oldest first. Past meals still follow the earlier ones. */
typealias UsePlans = List<UsePlan>

fun UsePlans.decide(command: UsePlanCommand): List<UsePlanEvent> =
    when (command) {
        is UsePlanCommand.SetPlan -> setPlan(command)
    }

private fun UsePlans.setPlan(command: UsePlanCommand.SetPlan): List<UsePlanEvent> {
    val now = command.at.toLocalDateTime(command.timeZone)
    val current = lastOrNull()
    if (current == null) {
        val lastDay = command.period?.lastDayFrom(now.date)
        return listOf(UsePlanCreatedEvent(command.batchId, now, lastDay, command.suitedMeals))
    }

    // After travelling west the clock can show less than when the current plan started.
    val start = maxOf(now, current.start)
    val lastDay =
        if (command.period == null) current.lastDay else command.period.lastDayFrom(start.date)
    if (lastDay == current.lastDay && command.suitedMeals == current.suitedMeals) return emptyList()

    return listOf(UsePlanChangedEvent(command.batchId, start, lastDay, command.suitedMeals))
}

fun UsePlans.apply(event: UsePlanEvent): UsePlans =
    when (event) {
        is UsePlanCreatedEvent -> listOf(UsePlan(event.start, event.lastDay, event.suitedMeals))
        is UsePlanChangedEvent -> {
            val changed = UsePlan(event.start, event.lastDay, event.suitedMeals)
            val first = first()
            // No day has passed yet, so the food counts as if it had been added like this.
            if (changed.start.date == first.start.date) listOf(changed.copy(start = first.start))
            else this + changed
        }
    }

fun Iterable<UsePlanEvent>.toUsePlans(): UsePlans =
    fold(emptyList()) { plans, event -> plans.apply(event) }

val usePlanDecider =
    Decider<UsePlanCommand, UsePlanEvent, UsePlans>(
        decide = { command, state -> state.decide(command) },
        evolve = { state, event -> state.apply(event) },
        initialState = emptyList(),
    )
