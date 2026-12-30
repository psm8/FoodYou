@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.Decider
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Where the user wants a diary entry to take its food from. */
@Serializable
sealed interface StashSource {
    @Serializable @SerialName("from-stash") data class FromStash(val stashId: StashId) : StashSource

    /** Follows the batch, also when it moves to another stash. */
    @Serializable @SerialName("from-batch") data class FromBatch(val batchId: BatchId) : StashSource

    /**
     * Every food from the stash where the entry used it up, or else from the first stash that has
     * it. An entry without a choice does the same, so this is stored only to go back to it.
     */
    @Serializable @SerialName("automatic") data object Automatic : StashSource

    @Serializable @SerialName("not-from-stash") data object NotFromStash : StashSource
}

/**
 * The last choice made for a diary entry. [released] holds the batches the entry had used and let
 * go of. They are batches and not a stash, because a batch can move to another stash.
 */
data class ChosenSource(val source: StashSource, val released: Set<BatchId>)

fun ChosenSource?.decide(command: StashSourceCommand): List<StashSourceEvent> =
    when (command) {
        is StashSourceCommand.Choose ->
            if (this == ChosenSource(command.source, command.released)) emptyList()
            else
                listOf(
                    StashSourceChosenEvent(
                        diaryEntryId = command.diaryEntryId,
                        source = command.source,
                        releasedBatchIds = command.released,
                    )
                )
    }

fun ChosenSource?.apply(event: StashSourceEvent): ChosenSource? =
    when (event) {
        is StashSourceChosenEvent -> ChosenSource(event.source, event.releasedBatchIds)
    }

fun Iterable<StashSourceEvent>.toChosenSource(): ChosenSource? =
    fold(null) { state, event -> state.apply(event) }

val stashSourceDecider =
    Decider<StashSourceCommand, StashSourceEvent, ChosenSource?>(
        decide = { command, state -> state.decide(command) },
        evolve = { state, event -> state.apply(event) },
        initialState = null,
    )
