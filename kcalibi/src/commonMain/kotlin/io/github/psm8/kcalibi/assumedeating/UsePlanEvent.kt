package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.stash.domain.BatchId
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Stored under a fixed name, so that the classes can be renamed and moved. See ADR-0003. */
@Serializable sealed interface UsePlanEvent : DomainEvent

@Serializable
@SerialName("kcalibi.use-plan-created")
data class UsePlanCreatedEvent(val batchId: BatchId, val start: LocalDateTime) : UsePlanEvent
