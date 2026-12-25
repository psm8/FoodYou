@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.Weight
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
 * @property stashes the stashes that have the food or whose used-up batch fed the entry. Empty when
 *   no stash has the food.
 * @property current what a saved entry follows before this edit, null for a new one.
 * @property selected where the food is really taken from. "Not from stash" when the picked or
 *   current stash cannot feed the entry, for example after its date changed.
 * @property toStore the source to store with the entry, null when the user picked no other one.
 * @property isShort whether the stash has less than the entry takes.
 * @property notReturned the food this edit frees but that stays gone, because its batch is used up.
 */
data class StashSourcePreview(
    val stashes: List<Stash>,
    val current: StashSource?,
    val selected: StashSource,
    val toStore: StashSource?,
    val isShort: Boolean,
    val notReturned: MeasuredFoodSnapshot?,
)

/**
 * Previews saving [entry] with the [chosen] source, or without a choice when it is null. [saved] is
 * the entry before this edit, null for a new one.
 */
fun EntryStashes.preview(
    entry: FoodDiaryEntry,
    saved: FoodDiaryEntry?,
    chosen: StashSource?,
    timeZone: TimeZone,
): StashSourcePreview {
    val ofFood = batches.filter { it.hasFoodOf(entry) }
    val followed = ofFood.followedBy(entry.id, released)
    val usable = stashesFor(entry, ofFood, timeZone)

    val current = if (saved == null) null else followed.sourceOf(entry)
    val wanted = chosen ?: current ?: automaticSource(entry, timeZone)
    val selected =
        wanted.takeIf { source -> usable.any { StashSource.FromStash(it.id) == source } }
            ?: StashSource.NotFromStash

    // Only a pick is stored, so an entry moved to another day and back takes its food again.
    val toStore = if (chosen == null) null else selected.takeIf { it != current }

    val scope =
        if (saved == null || toStore != null) BatchScope.FromSource(toStore)
        else BatchScope.OnlyUsed(released)
    return StashSourcePreview(
        stashes = usable,
        current = current,
        selected = selected,
        toStore = toStore,
        isShort = allocate(entry, scope, stashes, batches, timeZone).missing > 0.grams,
        notReturned = saved?.let { notReturned(entry, it, followed, toStore) },
    )
}

/** Stashes that have the food, and those whose used-up batch already fed the entry. */
private fun EntryStashes.stashesFor(
    entry: FoodDiaryEntry,
    ofFood: List<Batch>,
    timeZone: TimeZone,
): List<Stash> {
    val open = ofFood.filter { it.canFeed(entry, timeZone) }
    if (open.isEmpty()) return emptyList()

    val usedUp = ofFood.filter { it.isArchived && it.takenBy(entry) > 0.grams }
    val ids = (open + usedUp).map { it.stashId }.toSet()
    return stashes.filter { it.id in ids }
}

private fun EntryStashes.automaticSource(entry: FoodDiaryEntry, timeZone: TimeZone): StashSource {
    val taken = allocate(entry, BatchScope.FromSource(null), stashes, batches, timeZone).taken
    return batches.filter { it.id in taken }.sourceOf(entry)
}

/** The stash that gave the most, because batches of one entry can end up in several stashes. */
private fun List<Batch>.sourceOf(entry: FoodDiaryEntry): StashSource =
    maxByOrNull { it.takenBy(entry) }?.let { StashSource.FromStash(it.stashId) }
        ?: StashSource.NotFromStash

/** Compares with the [saved] entry: food an earlier edit freed was offered at that time. */
private fun notReturned(
    entry: FoodDiaryEntry,
    saved: FoodDiaryEntry,
    followed: List<Batch>,
    newSource: StashSource?,
): MeasuredFoodSnapshot? {
    val usedUp = followed.filter { it.isArchived }
    val stillFollowed = usedUp.filter { newSource == null || it.isIn(newSource) }
    val before = minOf(usedUp.takenBy(entry), saved.eatenWeight)
    val after = minOf(stillFollowed.takenBy(entry), entry.eatenWeight)
    if (before.grams - after.grams <= negligibleWeight.grams) return null
    if (!entry.snapshot.quantity.isAddable) return null

    // An untracked copy would not follow later changes to the food, so the batch's own is used.
    val food = entry.snapshot.snapshot as? TrackedFoodSnapshot ?: usedUp.last().snapshot.snapshot
    return MeasuredFoodSnapshot(food, entry.snapshot.quantity.withWeight(before - after))
}

private fun Batch.takenBy(entry: FoodDiaryEntry): Weight = taken[entry.id]?.amount ?: 0.grams

private fun List<Batch>.takenBy(entry: FoodDiaryEntry): Weight = map { it.takenBy(entry) }.sum()
