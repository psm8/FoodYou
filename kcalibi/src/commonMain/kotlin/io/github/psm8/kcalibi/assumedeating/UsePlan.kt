@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.stash.domain.BatchId
import kotlin.time.Instant

/** Makes a batch count as eaten in the meal at [start]. */
data class UsePlan(val start: Instant)

sealed interface UsePlanCommand {
    data class Create(val batchId: BatchId, val start: Instant) : UsePlanCommand
}

fun UsePlan?.decide(command: UsePlanCommand): List<UsePlanEvent> =
    when (command) {
        is UsePlanCommand.Create ->
            if (this == null) listOf(UsePlanCreatedEvent(command.batchId, command.start))
            else emptyList()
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
