@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.Decider

/** All stashes, ordered by stash priority. */
data class StashList(val stashes: List<Stash> = emptyList())

fun StashList.decide(command: StashListCommand): List<StashListEvent> =
    when (command) {
        is StashListCommand.Create -> {
            require(command.name.isNotBlank()) { "Stash name must not be blank" }
            if (stashes.any { it.id == command.id }) emptyList()
            else listOf(StashCreatedEvent(stashId = command.id, name = command.name))
        }
    }

fun StashList.apply(event: StashListEvent): StashList =
    when (event) {
        is StashCreatedEvent -> copy(stashes = stashes + Stash(event.stashId, event.name))
    }

fun Iterable<StashListEvent>.toStashList(): StashList =
    fold(StashList()) { state, event -> state.apply(event) }

val stashListDecider =
    Decider<StashListCommand, StashListEvent, StashList>(
        decide = { command, state -> state.decide(command) },
        evolve = { state, event -> state.apply(event) },
        initialState = StashList(),
    )
