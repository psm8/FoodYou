@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

/**
 * What dishes [used] from each batch, and the stashes [after] that.
 *
 * @property isShort whether a stash has less of an ingredient than a dish needs. An ingredient that
 *   no stash has does not count.
 */
data class Cooking(
    val used: Map<BatchId, Weight>,
    val after: EntryStashes,
    val isShort: Boolean = false,
)

/** Takes the ingredients of the [dishes] out as far as they go, one dish after another. */
fun EntryStashes.cook(dishes: List<MeasuredFoodSnapshot>): Cooking =
    dishes.fold(Cooking(emptyMap(), this)) { before, dish ->
        val (taken, missing) = before.after.ingredientsOf(dish)
        val used =
            before.after.batches
                .filter { it.id in taken }
                .associate { it.id to it.weightOf(taken.getValue(it.id)) }
        Cooking(
            used = before.used + used.mapValues { (id, weight) -> weight + before.usedFrom(id) },
            after = before.after.without(used),
            isShort = before.isShort || missing > 0.grams,
        )
    }

private fun Cooking.usedFrom(id: BatchId): Weight = used[id] ?: 0.grams

/** The same food a diary entry of the [dish] would take, except earlier batches of the dish. */
private fun EntryStashes.ingredientsOf(dish: MeasuredFoodSnapshot): Allocation =
    allocate(
        entry =
            FoodDiaryEntry(
                id = FoodDiaryEntryId(),
                profileIds = setOf(ProfileId()),
                snapshot = dish,
                // All food in the stashes is there to cook with, whenever it was added.
                timestamp = batches.maxOfOrNull { it.addedAt } ?: Instant.DISTANT_PAST,
                mealId = null,
            ),
        scope = BatchScope.FromSource(StashSource.Automatic),
        stashes = stashes,
        batches = batches.filterNot { it.snapshot.id.food == dish.id.food },
        timeZone = TimeZone.UTC,
    )

private fun EntryStashes.without(used: Map<BatchId, Weight>): EntryStashes =
    copy(
        batches =
            batches.map { batch ->
                val weight = used[batch.id] ?: return@map batch
                val left = (batch.weightLeft.grams - weight.grams).coerceAtLeast(0.0).grams
                val quantity = batch.snapshot.quantity
                batch.correctedTo(quantity.withWeight(left).amountIn(quantity))
            }
    )

/**
 * Stores what dishes left in this batch. [found] is what was really there after cooking, when a
 * check says so: more than expected means that the dish used less.
 */
internal fun Batch.leftByDishes(found: Weight = 0.grams) =
    BatchCommand.Correct(
        amountLeft = snapshot.quantity.withWeight(maxOf(weightLeft, found)),
        reason = StashCorrectionReason.UsedInDish,
    )
