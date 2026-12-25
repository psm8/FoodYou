@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.sum
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * What a diary entry takes from each batch in total, and how much its stash did not have. Nothing
 * is [missing] when no stash has the food.
 */
data class Allocation(val taken: Map<BatchId, Weight>, val missing: Weight)

/**
 * Decides which [batches] the [entry] takes its food from, oldest first.
 *
 * An entry that already used some of the [batches] keeps to those. Any other entry takes from the
 * first of the [stashes] that has the food. Batches added after the day of the entry are left out.
 */
fun allocate(
    entry: FoodDiaryEntry,
    stashes: List<Stash>,
    batches: List<Batch>,
    timeZone: TimeZone,
): Allocation {
    val used = batches.filter { entry.id in it.taken }
    val ofFood = used.ifEmpty { batches }.filter { it.snapshot.id.food == entry.snapshot.id.food }
    val open =
        ofFood
            .filter {
                !it.isArchived && it.addedAt.dateIn(timeZone) <= entry.timestamp.dateIn(timeZone)
            }
            .sortedBy { it.addedAt }
    val sources =
        if (used.isNotEmpty()) open
        else
            stashes
                .map { stash -> open.filter { it.stashId == stash.id } }
                .firstOrNull { it.isNotEmpty() }
                .orEmpty()

    // An archived batch keeps what it gave, so only the rest is spread over the open ones.
    val alreadyGiven = ofFood.filter { it.isArchived }.mapNotNull { it.taken[entry.id] }.sum()
    var needed = entry.eatenWeight.grams - alreadyGiven.grams
    val taken = buildMap {
        for (batch in sources) {
            if (needed <= negligibleWeight.grams) break
            val amount = minOf(needed, batch.availableTo(entry.id).grams)
            put(batch.id, amount.grams)
            needed -= amount
        }
    }
    val isShort = sources.isNotEmpty() && needed > negligibleWeight.grams
    return Allocation(taken = taken, missing = if (isShort) needed.grams else 0.grams)
}

/** Every profile on the entry ate the whole amount. */
private val FoodDiaryEntry.eatenWeight: Weight
    get() = snapshot.quantity.absoluteQuantity.forceWeight() * profileIds.size

/** An untracked copy counts as the food it was copied from. */
private val FoodSnapshotId.food: FoodSnapshotId
    get() = (this as? FoodSnapshotId.Anonymous)?.trackedId ?: this

private fun Instant.dateIn(timeZone: TimeZone): LocalDate = toLocalDateTime(timeZone).date
