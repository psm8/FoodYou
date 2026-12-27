@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.TrackedFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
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
 * @property stashes the stashes that have the food or, for a recipe, any part of it, and those
 *   whose closed batch fed the entry. Empty when no stash has the food.
 * @property withoutPick the stashes the food is taken from when the user picks none. More than one
 *   when the ingredients of a recipe come from different stashes.
 * @property automatic the stashes [StashSource.Automatic] would use. Empty unless it is worth a
 *   choice of its own: it uses more than one, and other ones than [withoutPick].
 * @property current the source a saved entry follows already, so picking it changes nothing. Null
 *   for a new entry and when there is no such single source.
 * @property selected where the food is really taken from, null for all stashes in [withoutPick]. A
 *   picked batch is shown as its stash. "Not from stash" when the pick or the current stash cannot
 *   feed the entry, for example after its date changed.
 * @property toStore the source to store with the entry, null when the user picked no other one.
 * @property isShort whether the stash has less of a food than saving takes. False when saving takes
 *   nothing new, also if the food has a larger size since.
 * @property notReturned the foods this edit frees but that stay gone, because their batches are
 *   used up.
 */
data class StashSourcePreview(
    val stashes: List<Stash>,
    val withoutPick: List<Stash>,
    val automatic: List<Stash>,
    val current: StashSource?,
    val selected: StashSource?,
    val toStore: StashSource?,
    val isShort: Boolean,
    val notReturned: List<MeasuredFoodSnapshot>,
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
    val ofFood = batches.withFoodOf(entry)
    val usable = stashesFor(entry, ofFood, timeZone)

    val automaticScope = BatchScope.FromSource(StashSource.Automatic)
    val scopeWithoutPick = if (saved == null) automaticScope else BatchScope.OnlyUsed(released)
    val feeding = stashesFeeding(entry, scopeWithoutPick, timeZone)
    val withoutPick = usable.filter { it.id in feeding }
    val feedingAutomatically = stashesFeeding(entry, automaticScope, timeZone)
    val automatic = usable.filter { it.id in feedingAutomatically }

    val followed = ofFood.followedBy(entry.id, released).map { it.stashId }.toSet()
    val current = if (saved != null && followed == feeding) withoutPick.singleSource() else null
    val picked =
        when (chosen) {
            null -> null
            StashSource.Automatic ->
                if (automatic == withoutPick) null
                else automatic.singleSource() ?: StashSource.Automatic
            is StashSource.FromStash ->
                chosen.takeIf { usable.any { it.id == chosen.stashId } } ?: StashSource.NotFromStash
            is StashSource.FromBatch ->
                chosen.takeIf {
                    ofFood.any { it.id == chosen.batchId && it.canFeed(entry, timeZone) }
                } ?: StashSource.NotFromStash
            StashSource.NotFromStash -> StashSource.NotFromStash
        }

    // Only a pick is stored, so an entry moved to another day and back takes its food again.
    val toStore = picked.takeIf { it != current }

    val scope = if (toStore != null) BatchScope.FromSource(toStore) else scopeWithoutPick
    val takesNothingNew = toStore == null && saved != null && isSameMeal(saved, entry, timeZone)
    return StashSourcePreview(
        stashes = usable,
        withoutPick = withoutPick,
        automatic = automatic.takeIf { it.size > 1 && it != withoutPick }.orEmpty(),
        current = current,
        selected =
            if (picked is StashSource.FromBatch)
                StashSource.FromStash(ofFood.first { it.id == picked.batchId }.stashId)
            else picked ?: withoutPick.singleSource(),
        toStore = toStore,
        isShort =
            !takesNothingNew &&
                allocate(entry, scope, stashes, batches, timeZone).missing > 0.grams,
        notReturned =
            if (saved == null) emptyList() else notReturned(entry, saved, scope, timeZone),
    )
}

/** What the next entry finds once the new [entry] is saved with the [chosen] source. */
fun EntryStashes.afterSaving(
    entry: FoodDiaryEntry,
    chosen: StashSource?,
    timeZone: TimeZone,
): EntryStashes {
    val source = preview(entry, saved = null, chosen, timeZone).toStore ?: StashSource.Automatic
    val scope = BatchScope.FromSource(source)
    val taken = allocate(entry, scope, stashes, batches, timeZone).taken
    return copy(
        batches =
            batches.map { batch ->
                val food = TakenFood(taken[batch.id] ?: return@map batch, entry.timestamp)
                val events = batch.decide(BatchCommand.SetTaken(entry.id, food))
                events.fold(batch) { state, event -> checkNotNull(state.apply(event)) }
            }
    )
}

/** Stashes that have the food, and those whose closed batch already fed the entry. */
private fun EntryStashes.stashesFor(
    entry: FoodDiaryEntry,
    ofFood: List<Batch>,
    timeZone: TimeZone,
): List<Stash> {
    val open = ofFood.filter { it.canFeed(entry, timeZone) }
    if (open.isEmpty()) return emptyList()

    val closed = ofFood.filter { it.fedBeforeClosing(entry) }
    val ids = (open + closed).map { it.stashId }.toSet()
    return stashes.filter { it.id in ids }
}

/** The stashes with a batch that gives food to the entry, or gave it and is closed. */
private fun EntryStashes.stashesFeeding(
    entry: FoodDiaryEntry,
    scope: BatchScope,
    timeZone: TimeZone,
): Set<StashId> =
    needsOf(entry, scope, stashes, batches, timeZone)
        .values
        .flatMap { need ->
            val taken = need.allocate(entry, timeZone).taken
            need.batches.filter { it.id in taken || it.fedBeforeClosing(entry) }
        }
        .map { it.stashId }
        .toSet()

/** Null when there are several. */
private fun List<Stash>.singleSource(): StashSource? =
    if (isEmpty()) StashSource.NotFromStash
    else singleOrNull()?.let { StashSource.FromStash(it.id) }

/** Compares with the [saved] entry: food an earlier edit freed was offered at that time. */
private fun EntryStashes.notReturned(
    entry: FoodDiaryEntry,
    saved: FoodDiaryEntry,
    scope: BatchScope,
    timeZone: TimeZone,
): List<MeasuredFoodSnapshot> {
    // Food in a removed batch was given up on purpose, so it is not offered again.
    fun isUsedUp(batch: Batch) = batch.state == BatchState.Archived && batch.id !in released

    val needs = needsOf(entry, scope, stashes, batches, timeZone)
    return needsOf(saved, BatchScope.OnlyUsed(released), stashes, batches, timeZone).mapNotNull {
        (id, savedNeed) ->
        val need = needs[id]
        val usedUp = savedNeed.batches.lastOrNull(::isUsedUp) ?: return@mapNotNull null
        val shown = need ?: savedNeed
        // The edit can put another package size on the entry, which alone frees no food.
        val before =
            minOf(savedNeed.takenBy(entry, ::isUsedUp), savedNeed.weight) *
                (savedNeed.uses.sizeRatioIn(usedUp) / shown.uses.sizeRatioIn(usedUp))
        val after =
            if (need == null) 0.grams else minOf(need.takenBy(entry, ::isUsedUp), need.weight)
        if (!isShortage(before.grams - after.grams)) return@mapNotNull null

        val (snapshot, quantity) = shown.uses.first().food
        if (!quantity.isAddable) return@mapNotNull null

        // An untracked copy would not follow later changes to the food, so the batch's own is used.
        val food = snapshot as? TrackedFoodSnapshot ?: usedUp.snapshot.snapshot
        MeasuredFoodSnapshot(food, quantity.withWeight(before - after))
    }
}
