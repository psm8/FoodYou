package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.event.DomainEvent
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Stored under a fixed name, so that the classes can be renamed and moved. See ADR-0003. */
@Serializable sealed interface StashListEvent : DomainEvent

@Serializable
@SerialName("kcalibi.stash-created")
data class StashCreatedEvent(val stashId: StashId, val name: String) : StashListEvent

@Serializable
@SerialName("kcalibi.stash-renamed")
data class StashRenamedEvent(val stashId: StashId, val name: String) : StashListEvent

/** [stashIds] are all stashes in their new order. */
@Serializable
@SerialName("kcalibi.stash-priority-changed")
data class StashPriorityChangedEvent(val stashIds: List<StashId>) : StashListEvent

/** The batches in the stash are removed before this, each with its own event. */
@Serializable
@SerialName("kcalibi.stash-deleted")
data class StashDeletedEvent(val stashId: StashId) : StashListEvent
