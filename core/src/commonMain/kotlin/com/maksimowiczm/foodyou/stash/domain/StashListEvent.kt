package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.event.DomainEvent
import kotlinx.serialization.Serializable

@Serializable sealed interface StashListEvent : DomainEvent

@Serializable data class StashCreatedEvent(val stashId: StashId, val name: String) : StashListEvent
