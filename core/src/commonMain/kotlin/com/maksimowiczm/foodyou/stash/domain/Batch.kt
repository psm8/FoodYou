@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.grams
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable

@Serializable data class BatchId(val value: Uuid = Uuid.random())

/** [snapshot] holds the food and the amount added, in the unit the user typed. */
data class Batch(
    val id: BatchId,
    val stashId: StashId,
    val snapshot: MeasuredFoodSnapshot,
    val addedAt: Instant,
) {
    val amountLeft: FoodSnapshotQuantity
        get() = snapshot.quantity
}

/**
 * False for an amount of zero, and for a package or serving size of zero, which remote products can
 * have.
 */
val FoodSnapshotQuantity.isAddable: Boolean
    get() = absoluteQuantity.forceWeight() > 0.grams

fun Batch?.decide(command: BatchCommand): List<BatchEvent> =
    when (command) {
        is BatchCommand.Add ->
            if (this == null) {
                require(command.snapshot.quantity.isAddable) { "Amount added must be positive" }
                listOf(
                    BatchAddedEvent(
                        batchId = command.id,
                        stashId = command.stashId,
                        snapshot = command.snapshot,
                        addedAt = command.addedAt,
                    )
                )
            } else {
                emptyList()
            }
    }

fun Batch?.apply(event: BatchEvent): Batch? =
    when (event) {
        is BatchAddedEvent ->
            Batch(
                id = event.batchId,
                stashId = event.stashId,
                snapshot = event.snapshot,
                addedAt = event.addedAt,
            )
    }

fun Iterable<BatchEvent>.toBatch(): Batch? = fold(null) { state, event -> state.apply(event) }

val batchDecider =
    Decider<BatchCommand, BatchEvent, Batch?>(
        decide = { command, state -> state.decide(command) },
        evolve = { state, event -> state.apply(event) },
        initialState = null,
    )
