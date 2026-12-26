@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.CompositeFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.totalWeight
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.sum
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * What a diary entry takes from each batch in total, and how much its stashes did not have. A food
 * that no stash has is not [missing], also when it is an ingredient.
 */
data class Allocation(val taken: Map<BatchId, Weight>, val missing: Weight)

/** Which batches a diary entry may take its food from. */
sealed interface BatchScope {
    data class FromSource(val source: StashSource) : BatchScope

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
    val allocations =
        needsOf(entry, scope, stashes, batches, timeZone).values.map {
            it.allocate(entry, timeZone)
        }
    return Allocation(
        taken = buildMap { allocations.forEach { putAll(it.taken) } },
        missing = allocations.map { it.missing }.sum(),
    )
}

/**
 * What a diary entry takes of one food in total, from the [batches] of that food in scope.
 *
 * @property food the food as the entry holds it, with the amount of its first use in a recipe.
 */
internal data class FoodNeed(
    val food: MeasuredFoodSnapshot,
    val weight: Weight,
    val batches: List<Batch>,
)

/**
 * The foods the [entry] takes: a dish in [scope] as it is, and a recipe without one as its
 * ingredients. A food used more than once in a recipe is one need, so no batch is promised twice.
 */
internal fun needsOf(
    entry: FoodDiaryEntry,
    scope: BatchScope,
    stashes: List<Stash>,
    batches: List<Batch>,
    timeZone: TimeZone,
): Map<FoodSnapshotId, FoodNeed> {
    fun batchesOf(food: FoodSnapshotId) =
        batches.filter { it.snapshot.id.food == food }.inScope(entry, scope, stashes, timeZone)

    // A closed dish that fed the entry still counts, or the ingredients would complete it.
    fun hasDish(recipe: FoodSnapshotId) =
        batchesOf(recipe).any { it.canFeed(entry, timeZone) || it.fedBeforeClosing(entry) }

    // Every profile on the entry ate the whole amount.
    val eaten = entry.snapshot.weight * entry.profileIds.size

    return entry.snapshot
        .split(eaten, ::hasDish)
        .groupBy { (food, _) -> food.id.food }
        .mapValues { (id, uses) ->
            FoodNeed(
                food = uses.first().first,
                weight = uses.map { (_, weight) -> weight }.sum(),
                batches = batchesOf(id),
            )
        }
}

private fun List<Batch>.inScope(
    entry: FoodDiaryEntry,
    scope: BatchScope,
    stashes: List<Stash>,
    timeZone: TimeZone,
): List<Batch> =
    when (scope) {
        is BatchScope.OnlyUsed -> followedBy(entry.id, scope.released)
        is BatchScope.FromSource ->
            when (scope.source) {
                is StashSource.FromStash -> filter { it.stashId == scope.source.stashId }
                is StashSource.FromBatch -> filter { it.id == scope.source.batchId }
                StashSource.Automatic -> {
                    val byStash = stashes.map { stash -> filter { it.stashId == stash.id } }
                    // Food from a closed batch is eaten already, even if an earlier stash has more.
                    val source =
                        byStash.firstOrNull { inStash ->
                            inStash.any { it.fedBeforeClosing(entry) }
                        }
                            ?: byStash.firstOrNull { inStash ->
                                inStash.any { it.canFeed(entry, timeZone) }
                            }
                    source.orEmpty()
                }
                StashSource.NotFromStash -> emptyList()
            }
    }

/** Splits [weight] of this food into ingredients, down to the ones that are no recipe or a dish. */
private fun MeasuredFoodSnapshot.split(
    weight: Weight,
    hasDish: (FoodSnapshotId) -> Boolean,
): List<Pair<MeasuredFoodSnapshot, Weight>> {
    if (snapshot !is CompositeFoodSnapshot || hasDish(id.food)) return listOf(this to weight)

    val wholeWeight = ingredients.totalWeight
    return ingredients.flatMap { it.split(it.weight * (weight / wholeWeight), hasDish) }
}

internal fun FoodNeed.allocate(entry: FoodDiaryEntry, timeZone: TimeZone): Allocation {
    val sources = batches.filter { it.canFeed(entry, timeZone) }.sortedBy { it.addedAt }

    // A closed batch keeps what it gave, so only the rest is spread over the open ones.
    val alreadyGiven = batches.filter { it.isClosed }.takenBy(entry)
    var needed = weight.grams - alreadyGiven.grams
    val taken = buildMap {
        for (batch in sources) {
            if (!isShortage(needed)) break
            val amount = minOf(needed, batch.availableTo(entry.id).grams)
            put(batch.id, amount.grams)
            needed -= amount
        }
    }
    val isShort = sources.isNotEmpty() && isShortage(needed)
    return Allocation(taken = taken, missing = if (isShort) needed.grams else 0.grams)
}

/** The batches the entry has used and not [released]. Only these follow its edits. */
internal fun List<Batch>.followedBy(
    diaryEntryId: FoodDiaryEntryId,
    released: Set<BatchId>,
): List<Batch> = filter { diaryEntryId in it.taken && it.id !in released }

/** The batches of the food on the entry or, for a recipe, of anything in it. */
internal fun List<Batch>.withFoodOf(entry: FoodDiaryEntry): List<Batch> {
    val foods = entry.snapshot.allFoods().toSet()
    return filter { it.snapshot.id.food in foods }
}

private fun MeasuredFoodSnapshot.allFoods(): List<FoodSnapshotId> =
    listOf(id.food) + ingredients.flatMap { it.allFoods() }

private val MeasuredFoodSnapshot.ingredients: List<MeasuredFoodSnapshot>
    get() =
        (snapshot as? CompositeFoodSnapshot)?.components.orEmpty().filter { it.weight > 0.grams }

private val MeasuredFoodSnapshot.weight: Weight
    get() = quantity.absoluteQuantity.forceWeight()

internal fun Batch.takenBy(entry: FoodDiaryEntry): Weight = taken[entry.id]?.amount ?: 0.grams

/** Such a batch still counts as a source: the entry has eaten its food already. */
internal fun Batch.fedBeforeClosing(entry: FoodDiaryEntry): Boolean =
    isClosed && takenBy(entry) > 0.grams

internal fun List<Batch>.takenBy(entry: FoodDiaryEntry): Weight = map { it.takenBy(entry) }.sum()

internal fun Batch.canFeed(entry: FoodDiaryEntry, timeZone: TimeZone): Boolean =
    !isClosed && isAddedInTimeFor(entry, timeZone)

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
