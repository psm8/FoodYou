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

        is StashListCommand.Rename -> {
            require(command.name.isNotBlank()) { "Stash name must not be blank" }
            val stash = stashes.find { it.id == command.id }
            if (stash == null || stash.name == command.name) emptyList()
            else listOf(StashRenamedEvent(command.id, command.name))
        }

        is StashListCommand.ChangePriority -> changePriority(command)

        is StashListCommand.Delete ->
            if (stashes.any { it.id == command.id }) listOf(StashDeletedEvent(command.id))
            else emptyList()
    }

private fun StashList.changePriority(
    command: StashListCommand.ChangePriority
): List<StashListEvent> {
    val ids = stashes.map { it.id }.toMutableList()
    val from = ids.indexOf(command.id)
    val to = from + command.by
    if (from !in ids.indices || to !in ids.indices || from == to) return emptyList()

    ids.add(to, ids.removeAt(from))
    return listOf(StashPriorityChangedEvent(ids))
}

fun StashList.apply(event: StashListEvent): StashList =
    when (event) {
        is StashCreatedEvent -> copy(stashes = stashes + Stash(event.stashId, event.name))

        is StashRenamedEvent ->
            copy(
                stashes =
                    stashes.map { if (it.id == event.stashId) it.copy(name = event.name) else it }
            )

        is StashPriorityChangedEvent ->
            copy(stashes = stashes.sortedBy { event.stashIds.indexOf(it.id) })

        is StashDeletedEvent -> copy(stashes = stashes.filterNot { it.id == event.stashId })
    }

fun Iterable<StashListEvent>.toStashList(): StashList =
    fold(StashList()) { state, event -> state.apply(event) }

val stashListDecider =
    Decider<StashListCommand, StashListEvent, StashList>(
        decide = { command, state -> state.decide(command) },
        evolve = { state, event -> state.apply(event) },
        initialState = StashList(),
    )
