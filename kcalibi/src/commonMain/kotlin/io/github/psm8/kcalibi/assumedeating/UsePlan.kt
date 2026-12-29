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
 * [suitedMeals] can contain deleted meals. [isDayOfPurchase] tells whether the food was bought on
 * the day of [start]. It is not worked out later, because that day depends on where the user was.
 */
data class UsePlan(
    val start: LocalDateTime,
    val lastDay: LocalDate?,
    val suitedMeals: Set<MealId>,
    val isDayOfPurchase: Boolean,
)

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
}

/** The use plans a batch has had, oldest first. Past meals still follow the earlier ones. */
typealias UsePlans = List<UsePlan>

fun UsePlans.decide(command: UsePlanCommand): List<UsePlanEvent> =
    when (command) {
        is UsePlanCommand.SetPlan -> setPlan(command)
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

private fun UsePlan.toEvent(batchId: BatchId) =
    UsePlanSetEvent(batchId, start, lastDay, suitedMeals, isDayOfPurchase)

fun UsePlans.apply(event: UsePlanEvent): UsePlans =
    when (event) {
        is UsePlanSetEvent -> {
            val plan = UsePlan(event.start, event.lastDay, event.suitedMeals, event.isDayOfPurchase)
            val replacesFirst = firstOrNull()?.start?.date == event.start.date
            if (replacesFirst) listOf(plan) else this + plan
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
