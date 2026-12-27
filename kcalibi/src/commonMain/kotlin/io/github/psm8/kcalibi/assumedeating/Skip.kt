@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.domain.BatchId
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * Says that a batch was not eaten in one meal of one day. It holds whatever use plan the batch gets
 * later, and has no effect once the meal is deleted.
 */
@Serializable data class Skip(val date: LocalDate, val mealId: MealId)

/** The skips of one batch that have not been undone. */
typealias Skips = Set<Skip>

sealed interface SkipCommand {
    data class Add(val batchId: BatchId, val skip: Skip) : SkipCommand

    data class Undo(val batchId: BatchId, val skip: Skip) : SkipCommand

    data class UndoAll(val batchId: BatchId) : SkipCommand
}

fun Skips.decide(command: SkipCommand): List<SkipEvent> =
    when (command) {
        is SkipCommand.Add ->
            if (command.skip in this) emptyList()
            else listOf(SkipAddedEvent(command.batchId, command.skip))

        is SkipCommand.Undo ->
            if (command.skip in this) listOf(SkipUndoneEvent(command.batchId, command.skip))
            else emptyList()

        is SkipCommand.UndoAll -> map { SkipUndoneEvent(command.batchId, it) }
    }

fun Skips.apply(event: SkipEvent): Skips =
    when (event) {
        is SkipAddedEvent -> this + event.skip
        is SkipUndoneEvent -> this - event.skip
    }

fun Iterable<SkipEvent>.toSkips(): Skips = fold(emptySet()) { skips, event -> skips.apply(event) }

val skipDecider =
    Decider<SkipCommand, SkipEvent, Skips>(
        decide = { command, state -> state.decide(command) },
        evolve = { state, event -> state.apply(event) },
        initialState = emptySet(),
    )
