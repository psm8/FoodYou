package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.event.DomainEvent
import kotlinx.serialization.Serializable

@Serializable sealed interface StashListEvent : DomainEvent

@Serializable data class StashCreatedEvent(val stashId: StashId, val name: String) : StashListEvent

@Serializable data class StashRenamedEvent(val stashId: StashId, val name: String) : StashListEvent

/** [stashIds] are all stashes in their new order. */
@Serializable data class StashPriorityChangedEvent(val stashIds: List<StashId>) : StashListEvent

/** The batches in the stash are removed before this, each with its own event. */
@Serializable data class StashDeletedEvent(val stashId: StashId) : StashListEvent
