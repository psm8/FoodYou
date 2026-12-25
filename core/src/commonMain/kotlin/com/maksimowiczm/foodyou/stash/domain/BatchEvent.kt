package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.event.DomainEvent
import kotlin.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.InstantComponentSerializer

@Serializable sealed interface BatchEvent : DomainEvent

/** [snapshot] holds the food and the amount added, in the unit the user typed. */
@Serializable
data class BatchAddedEvent(
    val batchId: BatchId,
    val stashId: StashId,
    val snapshot: MeasuredFoodSnapshot,
    @Serializable(with = InstantComponentSerializer::class) val addedAt: Instant,
) : BatchEvent
