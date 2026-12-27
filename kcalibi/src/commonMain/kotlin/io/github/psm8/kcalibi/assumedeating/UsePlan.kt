@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.stash.domain.BatchId
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Makes a batch count as eaten in the meal at [start]. That is the time on the clock where the food
 * was added, so that it stays on its day when the user travels, as logged food does.
 */
data class UsePlan(val start: LocalDateTime)

sealed interface UsePlanCommand {
    data class Create(val batchId: BatchId, val addedAt: Instant, val timeZone: TimeZone) :
        UsePlanCommand
}

fun UsePlan?.decide(command: UsePlanCommand): List<UsePlanEvent> =
    when (command) {
        is UsePlanCommand.Create ->
            if (this == null) {
                val start = command.addedAt.toLocalDateTime(command.timeZone)
                listOf(UsePlanCreatedEvent(command.batchId, start))
            } else {
                emptyList()
            }
    }

fun UsePlan?.apply(event: UsePlanEvent): UsePlan? =
    when (event) {
        is UsePlanCreatedEvent -> UsePlan(event.start)
    }

fun Iterable<UsePlanEvent>.toUsePlan(): UsePlan? = fold(null) { state, event -> state.apply(event) }

val usePlanDecider =
    Decider<UsePlanCommand, UsePlanEvent, UsePlan?>(
        decide = { command, state -> state.decide(command) },
        evolve = { state, event -> state.apply(event) },
        initialState = null,
    )
