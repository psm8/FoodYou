package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.stash.domain.BatchId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Stored under a fixed name, so that the classes can be renamed and moved. See ADR-0003. */
@Serializable sealed interface SkipEvent : DomainEvent

@Serializable
@SerialName("kcalibi.skip-added")
data class SkipAddedEvent(val batchId: BatchId, val skip: Skip) : SkipEvent

@Serializable
@SerialName("kcalibi.skip-undone")
data class SkipUndoneEvent(val batchId: BatchId, val skip: Skip) : SkipEvent
