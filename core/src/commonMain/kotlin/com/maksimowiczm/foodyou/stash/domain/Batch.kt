@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milligrams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.common.domain.sum
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable

@Serializable data class BatchId(val value: Uuid = Uuid.random())

/** Thirds of a package do not add up exactly. Less than this counts as nothing. */
internal val negligibleWeight = 1.milligrams

/** What a diary entry took from a batch, and when that entry was eaten. */
data class TakenFood(val amount: Weight, val entryTimestamp: Instant)

/**
 * [snapshot] holds the food and the amount added, in the unit the user typed. [taken] holds what
 * each diary entry took. An entry that gave everything back stays in it with zero.
 */
data class Batch(
    val id: BatchId,
    val stashId: StashId,
    val snapshot: MeasuredFoodSnapshot,
    val addedAt: Instant,
    val taken: Map<FoodDiaryEntryId, TakenFood> = emptyMap(),
    val isArchived: Boolean = false,
) {
    private val weightAdded: Weight
        get() = snapshot.quantity.absoluteQuantity.forceWeight()

    private val weightLeft: Weight
        get() = weightLeftAfter(taken)

    /** The amount left, in the unit the batch was added in. */
    val amountLeft: FoodSnapshotQuantity
        get() =
            when (val added = snapshot.quantity) {
                is FoodSnapshotQuantity.Weight ->
                    added.copy(absoluteWeight = weightLeft.inUnit(added.absoluteWeight.unit))
                is FoodSnapshotQuantity.Volume ->
                    added.copy(
                        absoluteVolume =
                            weightLeft.grams.milliliters.inUnit(added.absoluteVolume.unit)
                    )
                is FoodSnapshotQuantity.Package ->
                    added.copy(packages = added.packages * (weightLeft / weightAdded))
                is FoodSnapshotQuantity.Serving ->
                    added.copy(servings = added.servings * (weightLeft / weightAdded))
            }

    val isUsedUp: Boolean
        get() = weightLeft <= negligibleWeight

    /** What is left, plus what the entry already took. */
    fun availableTo(diaryEntryId: FoodDiaryEntryId): Weight = weightLeftAfter(taken - diaryEntryId)

    private fun weightLeftAfter(taken: Map<FoodDiaryEntryId, TakenFood>): Weight =
        (weightAdded.grams - taken.values.map { it.amount }.sum().grams).coerceAtLeast(0.0).grams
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

        is BatchCommand.SetTaken ->
            if (this == null || isArchived) emptyList()
            else setTaken(command.diaryEntryId, command.taken)
    }

private fun Batch.setTaken(diaryEntryId: FoodDiaryEntryId, wanted: TakenFood): List<BatchEvent> {
    val possible = wanted.copy(amount = minOf(wanted.amount, availableTo(diaryEntryId)))
    if (possible == taken[diaryEntryId]) return emptyList()

    val event = BatchAmountTakenEvent(id, diaryEntryId, possible.amount, possible.entryTimestamp)
    val isUsedUp = checkNotNull(apply(event)).isUsedUp
    return if (isUsedUp) listOf(event, BatchArchivedEvent(id)) else listOf(event)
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

        is BatchAmountTakenEvent ->
            this?.copy(
                taken =
                    taken + (event.diaryEntryId to TakenFood(event.amount, event.entryTimestamp))
            )

        is BatchArchivedEvent -> this?.copy(isArchived = true)
    }

fun Iterable<BatchEvent>.toBatch(): Batch? = fold(null) { state, event -> state.apply(event) }

val batchDecider =
    Decider<BatchCommand, BatchEvent, Batch?>(
        decide = { command, state -> state.decide(command) },
        evolve = { state, event -> state.apply(event) },
        initialState = null,
    )
