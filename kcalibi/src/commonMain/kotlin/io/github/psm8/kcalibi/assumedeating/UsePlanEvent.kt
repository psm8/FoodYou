package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.stash.domain.BatchId
import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.InstantComponentSerializer

/** Stored under a fixed name, so that the classes can be renamed and moved. See ADR-0003. */
@Serializable sealed interface UsePlanEvent : DomainEvent

@Serializable
@SerialName("kcalibi.use-plan-created")
data class UsePlanCreatedEvent(
    val batchId: BatchId,
    @Serializable(with = InstantComponentSerializer::class) val start: Instant,
) : UsePlanEvent
