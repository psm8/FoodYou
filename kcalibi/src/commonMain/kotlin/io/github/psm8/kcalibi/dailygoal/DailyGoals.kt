@file:MustUseReturnValues

package io.github.psm8.kcalibi.dailygoal

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.Energy
import com.maksimowiczm.foodyou.common.domain.EnergyUnit
import com.maksimowiczm.foodyou.common.domain.kilocalories
import com.maksimowiczm.foodyou.common.domain.toEnergy
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Far more than anyone eats in a day, but less than a usual goal with a digit too many. */
val maxDailyGoal: Energy = 10_000.kilocalories

/** The daily goals of one profile, from the [changes] in the order they were made. */
data class DailyGoals(private val changes: List<DailyGoalEvent> = emptyList()) {
    /**
     * Null without a goal. The last change counts even when an earlier one starts later, which
     * happens after flying west or setting the clock back.
     */
    fun goalOn(date: LocalDate): Energy? =
        when (val change = changes.lastOrNull { it.from <= date }) {
            is DailyGoalSetEvent -> change.kilocalories.kilocalories
            is DailyGoalRemovedEvent,
            null -> null
        }

    /** The goal of the day it is at that [time] where the device is. */
    fun goalAt(time: Instant): Energy? = goalOn(time.localDate)

    internal fun changedBy(event: DailyGoalEvent) = DailyGoals(changes + event)
}

internal val Instant.localDate: LocalDate
    get() = toLocalDateTime(TimeZone.currentSystemDefault()).date

enum class DailyGoalError {
    NotANumber,
    NotPositive,
    TooLarge,
}

/** Reads a goal typed as a whole number in the [unit]. */
fun parseDailyGoal(text: String, unit: EnergyUnit): Result<Energy, DailyGoalError> {
    val number = text.trim().toLongOrNull() ?: return Err(DailyGoalError.NotANumber)
    if (number <= 0) return Err(DailyGoalError.NotPositive)

    val goal = number.toDouble().toEnergy(unit)
    return if (goal > maxDailyGoal) Err(DailyGoalError.TooLarge) else Ok(goal)
}

sealed interface DailyGoalCommand {
    data class Set(val goal: Energy, val today: LocalDate) : DailyGoalCommand

    data class Remove(val today: LocalDate) : DailyGoalCommand
}

private fun decide(command: DailyGoalCommand): List<DailyGoalEvent> =
    when (command) {
        is DailyGoalCommand.Set -> {
            require(command.goal.kilocalories > 0 && command.goal <= maxDailyGoal) {
                "Not a daily goal: ${command.goal}"
            }
            listOf(DailyGoalSetEvent(command.today, command.goal.kilocalories))
        }

        is DailyGoalCommand.Remove -> listOf(DailyGoalRemovedEvent(command.today))
    }

fun Iterable<DailyGoalEvent>.toDailyGoals(): DailyGoals =
    fold(DailyGoals()) { goals, event -> goals.changedBy(event) }

val dailyGoalDecider =
    Decider<DailyGoalCommand, DailyGoalEvent, DailyGoals>(
        decide = { command, _ -> decide(command) },
        evolve = { state, event -> state.changedBy(event) },
        initialState = DailyGoals(),
    )
