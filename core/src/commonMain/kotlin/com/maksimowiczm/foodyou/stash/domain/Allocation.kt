@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.sum
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * What a diary entry takes from each batch in total, and how much its stash did not have. Nothing
 * is [missing] when no stash has the food.
 */
data class Allocation(val taken: Map<BatchId, Weight>, val missing: Weight)

/** Which batches a diary entry may take its food from. */
sealed interface BatchScope {
    /** The batches of the chosen [source], or of the first stash that has the food when null. */
    data class FromSource(val source: StashSource?) : BatchScope

    /** Only the batches the entry already used, without the [released] ones. */
    data class OnlyUsed(val released: Set<BatchId>) : BatchScope
}

/**
 * Decides which [batches] in [scope] the [entry] takes its food from, oldest first. [batches] must
 * include the ones it already used. Batches added after the day of the entry are left out.
 */
fun allocate(
    entry: FoodDiaryEntry,
    scope: BatchScope,
    stashes: List<Stash>,
    batches: List<Batch>,
    timeZone: TimeZone,
): Allocation {
    val ofFood = batches.filter { it.hasFoodOf(entry) }
    fun List<Batch>.open() = filter { it.canFeed(entry, timeZone) }.sortedBy { it.addedAt }
    val inScope =
        when (scope) {
            is BatchScope.OnlyUsed -> ofFood.followedBy(entry.id, scope.released)
            is BatchScope.FromSource ->
                if (scope.source != null) ofFood.filter { it.isIn(scope.source) }
                else
                    stashes
                        .map { stash -> ofFood.filter { it.stashId == stash.id } }
                        .firstOrNull { it.open().isNotEmpty() }
                        .orEmpty()
        }
    val sources = inScope.open()

    // An archived batch keeps what it gave, so only the rest is spread over the open ones.
    val alreadyGiven =
        inScope.filter { it.isArchived }.mapNotNull { it.taken[entry.id]?.amount }.sum()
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

/** The batches the entry has used and not [released]. Only these follow its edits. */
internal fun List<Batch>.followedBy(
    diaryEntryId: FoodDiaryEntryId,
    released: Set<BatchId>,
): List<Batch> = filter { diaryEntryId in it.taken && it.id !in released }

/** Every profile on the entry ate the whole amount. */
internal val FoodDiaryEntry.eatenWeight: Weight
    get() = snapshot.quantity.absoluteQuantity.forceWeight() * profileIds.size

internal fun Batch.hasFoodOf(entry: FoodDiaryEntry): Boolean =
    snapshot.id.food == entry.snapshot.id.food

internal fun Batch.canFeed(entry: FoodDiaryEntry, timeZone: TimeZone): Boolean =
    !isArchived && isAddedInTimeFor(entry, timeZone)

/**
 * A batch the entry took from stays in time until the entry itself moves: the same two moments can
 * fall on other days in another time zone.
 */
private fun Batch.isAddedInTimeFor(entry: FoodDiaryEntry, timeZone: TimeZone): Boolean {
    val taken = taken[entry.id]
    val isSettled =
        taken != null && taken.amount > 0.grams && taken.entryTimestamp == entry.timestamp
    return isSettled || addedAt.dateIn(timeZone) <= entry.timestamp.dateIn(timeZone)
}

/** An untracked copy counts as the food it was copied from. */
private val FoodSnapshotId.food: FoodSnapshotId
    get() = (this as? FoodSnapshotId.Anonymous)?.trackedId ?: this

private fun Instant.dateIn(timeZone: TimeZone): LocalDate = toLocalDateTime(timeZone).date
