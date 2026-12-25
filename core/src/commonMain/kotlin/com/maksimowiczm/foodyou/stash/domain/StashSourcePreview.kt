@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.TrackedFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.sum
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import kotlinx.datetime.TimeZone

/** The [batches] a diary entry can use or has used, and the ones among them it has [released]. */
data class EntryStashes(
    val stashes: List<Stash>,
    val batches: List<Batch>,
    val released: Set<BatchId>,
)

/**
 * What saving a diary entry would do to the stashes.
 *
 * @property stashes the stashes to choose from, empty when no stash has the food.
 * @property current what a saved entry uses, null for a new one.
 * @property selected the chosen source, or the one used without a choice.
 * @property isShort whether the stash has less than the entry takes.
 * @property notReturned the food the entry no longer takes but that stays gone, because its batch
 *   is used up.
 */
data class StashSourcePreview(
    val stashes: List<Stash>,
    val current: StashSource?,
    val selected: StashSource,
    val isShort: Boolean,
    val notReturned: MeasuredFoodSnapshot?,
)

/** Previews saving [entry] with the [chosen] source, or without a choice when it is null. */
fun EntryStashes.preview(
    entry: FoodDiaryEntry,
    isNew: Boolean,
    chosen: StashSource?,
    timeZone: TimeZone,
): StashSourcePreview {
    val ofFood = batches.filter { it.hasFoodOf(entry) }
    val used = ofFood.filter { entry.id in it.taken && it.id !in released }
    val current = if (isNew) null else used.sourceOf(entry)

    val scope =
        if (isNew || chosen != null) BatchScope.FromSource(chosen)
        else BatchScope.OnlyUsed(released)
    val allocation = allocate(entry, scope, stashes, batches, timeZone)
    val automatic = ofFood.filter { it.id in allocation.taken }.sourceOf(entry)

    val hasFood = ofFood.any { it.canFeed(entry, timeZone) }
    return StashSourcePreview(
        stashes =
            stashes.filter { stash ->
                hasFood &&
                    ofFood.any {
                        it.stashId == stash.id &&
                            (entry.id in it.taken || it.canFeed(entry, timeZone))
                    }
            },
        current = current,
        selected = chosen ?: current ?: automatic,
        isShort = allocation.missing > 0.grams,
        notReturned = notReturned(entry, used, chosen),
    )
}

/** The stash that gave the most, because batches of one entry can end up in several stashes. */
private fun List<Batch>.sourceOf(entry: FoodDiaryEntry): StashSource =
    maxByOrNull { it.taken[entry.id]?.amount ?: 0.grams }?.let { StashSource.FromStash(it.stashId) }
        ?: StashSource.NotFromStash

private fun notReturned(
    entry: FoodDiaryEntry,
    used: List<Batch>,
    chosen: StashSource?,
): MeasuredFoodSnapshot? {
    val usedUp = used.filter { it.isArchived }
    val given = usedUp.takenBy(entry)
    val kept =
        minOf(
            usedUp.filter { chosen == null || it.isIn(chosen) }.takenBy(entry),
            entry.eatenWeight,
        )
    val rest = (given.grams - kept.grams).grams
    if (rest <= negligibleWeight || !entry.snapshot.quantity.isAddable) return null

    // An untracked copy would not follow later changes to the food, so the batch's own is used.
    val food = entry.snapshot.snapshot as? TrackedFoodSnapshot ?: usedUp.last().snapshot.snapshot
    return MeasuredFoodSnapshot(food, entry.snapshot.quantity.withWeight(rest))
}

private fun List<Batch>.takenBy(entry: FoodDiaryEntry) = mapNotNull {
    it.taken[entry.id]?.amount
}
    .sum()
