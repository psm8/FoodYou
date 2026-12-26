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

/** Whether this many grams more than there are is a real shortage. */
internal fun isShortage(grams: Double): Boolean = grams > negligibleWeight.grams

/** What a diary entry took from a batch, and when that entry was eaten. */
data class TakenFood(val amount: Weight, val entryTimestamp: Instant)

enum class BatchState {
    Open,
    Archived,
    Removed,
}

/**
 * [snapshot] holds the food and the amount added, in the unit the user typed. [taken] holds what
 * each diary entry took. An entry that gave everything back stays in it with zero. [correctedGrams]
 * is what stash corrections added, negative when they removed food. [takenBeforeCorrection] is what
 * entries had taken when the amount left was last corrected.
 */
data class Batch(
    val id: BatchId,
    val stashId: StashId,
    val snapshot: MeasuredFoodSnapshot,
    val addedAt: Instant,
    val taken: Map<FoodDiaryEntryId, TakenFood> = emptyMap(),
    val correctedGrams: Double = 0.0,
    val takenBeforeCorrection: Map<FoodDiaryEntryId, Weight> = emptyMap(),
    val state: BatchState = BatchState.Open,
) {
    /** Entries, corrections and moves no longer change a closed batch. It keeps what was taken. */
    val isClosed: Boolean
        get() = state != BatchState.Open

    private val weightAdded: Weight
        get() = snapshot.quantity.absoluteQuantity.forceWeight()

    private val weightLeft: Weight
        get() = (uncorrectedGrams + correctedGrams).coerceAtLeast(0.0).grams

    private val uncorrectedGrams: Double
        get() = weightAdded.grams - taken.values.map { it.amount }.sum().grams

    /** The amount left, in the unit the batch was added in. */
    val amountLeft: FoodSnapshotQuantity
        get() = snapshot.quantity.withWeight(weightLeft)

    /** An open batch is used up only when its package or serving size was corrected. */
    val isUsedUp: Boolean
        get() = weightLeft <= negligibleWeight

    /** What is left, plus what the entry already took. */
    fun availableTo(diaryEntryId: FoodDiaryEntryId): Weight =
        weightLeft + (taken[diaryEntryId]?.amount ?: 0.grams)

    /** This batch with exactly [amountLeft] left, whatever entries took before. */
    internal fun correctedTo(amountLeft: FoodSnapshotQuantity): Batch =
        copy(
            correctedGrams = amountLeft.absoluteQuantity.forceWeight().grams - uncorrectedGrams,
            takenBeforeCorrection = taken.mapValues { it.value.amount },
        )

    internal fun withFood(event: BatchFoodChangedEvent): Batch {
        val factors = event.resizedTaken.associate { it.diaryEntryId to it.factor }
        val resized = copy(snapshot = event.snapshot)
        val before = takenBeforeCorrection.mapValues { (id, amount) ->
            amount * (factors[id] ?: 1.0)
        }
        // The amount left was corrected in the unit of the batch, so it grows with the batch.
        val growth = resized.weightAdded / weightAdded
        val leftWithoutTaking = correctedGrams - takenBeforeCorrection.values.sum().grams
        return resized.copy(
            taken =
                taken.mapValues { (id, food) ->
                    food.copy(amount = food.amount * (factors[id] ?: 1.0))
                },
            correctedGrams = leftWithoutTaking * growth + before.values.sum().grams,
            takenBeforeCorrection = before,
        )
    }
}

/** The food that is gone when only [left] is left, or null when nothing is. */
fun Batch.goneWhenLeft(left: FoodSnapshotQuantity): MeasuredFoodSnapshot? {
    val before = amountLeft.absoluteQuantity.forceWeight()
    val after = left.absoluteQuantity.forceWeight()
    if (before <= after) return null

    return snapshot.copy(quantity = snapshot.quantity.withWeight(before - after))
}

/** Whether [quantity] is more than what is left. */
fun Batch.hasLessThan(quantity: FoodSnapshotQuantity): Boolean {
    val missing =
        quantity.absoluteQuantity.forceWeight().grams -
            amountLeft.absoluteQuantity.forceWeight().grams
    return isShortage(missing)
}

/** This much weight, in the same unit. */
fun FoodSnapshotQuantity.withWeight(weight: Weight): FoodSnapshotQuantity =
    when (this) {
        is FoodSnapshotQuantity.Weight -> copy(absoluteWeight = weight.inUnit(absoluteWeight.unit))
        is FoodSnapshotQuantity.Volume ->
            copy(absoluteVolume = weight.grams.milliliters.inUnit(absoluteVolume.unit))
        is FoodSnapshotQuantity.Package ->
            copy(packages = packages * (weight / absoluteQuantity.forceWeight()))
        is FoodSnapshotQuantity.Serving ->
            copy(servings = servings * (weight / absoluteQuantity.forceWeight()))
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
            if (this == null || isClosed) emptyList()
            else setTaken(command.diaryEntryId, command.taken)

        is BatchCommand.Correct -> if (this == null || isClosed) emptyList() else correct(command)

        is BatchCommand.ChangeFood ->
            if (this == null || isClosed) emptyList() else changeFood(command)

        is BatchCommand.Move ->
            if (this == null || isClosed || stashId == command.stashId) emptyList()
            else listOf(BatchMovedEvent(id, command.stashId))

        is BatchCommand.Remove ->
            if (this == null || state == BatchState.Removed) emptyList()
            else listOf(BatchRemovedEvent(id))
    }

private fun Batch.setTaken(diaryEntryId: FoodDiaryEntryId, wanted: TakenFood): List<BatchEvent> {
    val possible = wanted.copy(amount = minOf(wanted.amount, availableTo(diaryEntryId)))
    if (possible == taken[diaryEntryId]) return emptyList()

    val event = BatchAmountTakenEvent(id, diaryEntryId, possible.amount, possible.entryTimestamp)
    // A smaller package can use up the batch, but only taking food archives it.
    val before = taken[diaryEntryId]?.amount ?: 0.grams
    val takesMore = isShortage(possible.amount.grams - before.grams)
    return if (takesMore) archivedIfUsedUpBy(event) else listOf(event)
}

private fun Batch.correct(command: BatchCommand.Correct): List<BatchEvent> {
    if (correctedTo(command.amountLeft).correctedGrams == correctedGrams) return emptyList()

    val isLowered = goneWhenLeft(command.amountLeft) != null
    val reason = command.reason.takeIf { isLowered }
    return archivedIfUsedUpBy(BatchAmountCorrectedEvent(id, command.amountLeft, reason))
}

private fun Batch.archivedIfUsedUpBy(event: BatchEvent): List<BatchEvent> {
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

        is BatchAmountCorrectedEvent -> this?.correctedTo(event.amountLeft)

        is BatchFoodChangedEvent -> this?.withFood(event)

        is BatchArchivedEvent -> this?.copy(state = BatchState.Archived)

        is BatchMovedEvent -> this?.copy(stashId = event.stashId)

        is BatchRemovedEvent -> this?.copy(state = BatchState.Removed)
    }

fun Iterable<BatchEvent>.toBatch(): Batch? = fold(null) { state, event -> state.apply(event) }

val batchDecider =
    Decider<BatchCommand, BatchEvent, Batch?>(
        decide = { command, state -> state.decide(command) },
        evolve = { state, event -> state.apply(event) },
        initialState = null,
    )
