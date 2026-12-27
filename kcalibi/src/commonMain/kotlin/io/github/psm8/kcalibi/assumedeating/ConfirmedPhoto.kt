@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.photologging.domain.PhotoPurpose
import com.maksimowiczm.foodyou.stash.application.NewDiaryEntry
import com.maksimowiczm.foodyou.stash.application.afterSaving
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.EntryStashes
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.cook
import com.maksimowiczm.foodyou.stash.domain.food
import com.maksimowiczm.foodyou.stash.domain.withWeight
import kotlin.math.abs
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** A scale photo with what the user confirmed. The [id] stays the same when it is saved again. */
sealed interface ConfirmedPhoto {
    val id: FoodDiaryEntryId

    data class Eaten(val entry: NewDiaryEntry) : ConfirmedPhoto {
        override val id = entry.command.id
    }

    /** Food of a stash that was weighed: what is left of it or what was thrown away. */
    sealed interface InStash : ConfirmedPhoto {
        val stashId: StashId
        val food: MeasuredFoodSnapshot
    }

    data class Left(
        override val id: FoodDiaryEntryId,
        override val stashId: StashId,
        override val food: MeasuredFoodSnapshot,
    ) : InStash

    data class ThrownAway(
        override val id: FoodDiaryEntryId,
        override val stashId: StashId,
        override val food: MeasuredFoodSnapshot,
    ) : InStash

    /** [stashId] is null when there is no stash yet. */
    data class New(
        override val id: FoodDiaryEntryId,
        val stashId: StashId?,
        val purchase: Purchase,
    ) : ConfirmedPhoto
}

/** The new food that takes its ingredients out of the stashes. */
internal fun List<ConfirmedPhoto>.dishes(): List<ConfirmedPhoto.New> =
    filterIsInstance<ConfirmedPhoto.New>().filter { it.purchase.takesIngredients == true }

/** Less than this between the scale and the stash is inaccuracy and not food. */
private val scaleTolerance = 5.grams

/** An untracked copy counts as the food it was copied from. */
internal fun Batch.isOf(stashId: StashId, food: FoodSnapshotId): Boolean =
    this.stashId == stashId && snapshot.id.food == food.food

/** What the photos of one food show, when its stash [held] this much before. */
private class FoodOnScale(photos: List<ConfirmedPhoto.InStash>, held: Double) {
    private val left = photos.filterIsInstance<ConfirmedPhoto.Left>()
    val isLeftKnown = left.isNotEmpty()
    private val shownAsThrownAway =
        photos.filterIsInstance<ConfirmedPhoto.ThrownAway>().sumOf { it.food.grams }

    /** What was thrown away was still there, so it does not count as eaten. */
    val found = left.sumOf { it.food.grams } + shownAsThrownAway

    /** Zero when the scale can only be inaccurate. */
    val difference = (found - held).takeUnless { abs(it) < scaleTolerance.grams } ?: 0.0

    /** All of it when only that was photographed, or else a few grams would stay behind. */
    val thrownAway =
        if (!isLeftKnown && shownAsThrownAway > 0 && difference == 0.0) held else shownAsThrownAway
}

/**
 * What a photo is compared with.
 *
 * @property expected how much the stash should have.
 * @property isMore whether the photos of the food show more than that.
 */
data class StashComparison(val expected: Weight, val isMore: Boolean)

/**
 * Compares the [food] on all [photos] with the stash with [stashId] as [checkPhotos] does, before
 * anything is saved.
 */
fun EntryStashes.compare(
    stashId: StashId,
    food: FoodSnapshotId,
    purpose: PhotoPurpose,
    photos: List<ConfirmedPhoto>,
    timeZone: TimeZone,
): StashComparison {
    val eaten = photos.filterIsInstance<ConfirmedPhoto.Eaten>().map { it.entry }
    val held =
        cook(photos.dishes().map { it.purchase.food })
            .after
            .afterSaving(eaten, timeZone)
            .batches
            .filter { it.isOf(stashId, food) }
            .sumOf { it.gramsLeft }
    val ofFood =
        photos.filterIsInstance<ConfirmedPhoto.InStash>().filter {
            it.stashId == stashId && it.food.id.food == food.food
        }
    val onScale = FoodOnScale(ofFood, held)
    val expected = if (purpose == PhotoPurpose.Left) held - onScale.thrownAway else held
    return StashComparison(expected.coerceAtLeast(0.0).grams, isMore = onScale.difference > 0)
}

/**
 * Checks the food on the [photos] against the [batches], oldest first, after new dishes and eaten
 * food were taken from them. Photos of the same food in one stash are different food, so their
 * weights are added up, in any order. Food that was thrown away is not logged.
 *
 * What is left after some was eaten in the current meal is for later ones, as in [checkLeftovers].
 */
internal fun checkPhotos(
    photos: List<ConfirmedPhoto>,
    batches: List<AssumedBatch>,
    meals: AssumedMeals,
    now: LocalDateTime,
    timeZone: TimeZone,
): List<CheckResult> {
    val eatenToday =
        photos
            .filterIsInstance<ConfirmedPhoto.Eaten>()
            .map { it.entry.command }
            .filter { it.entryTimestamp.toLocalDateTime(timeZone).date == now.date }
    return photos
        .filterIsInstance<ConfirmedPhoto.InStash>()
        .groupBy { it.stashId to it.food.id.food }
        .flatMap { (key, ofFood) ->
            val (stashId, food) = key
            val held = batches.filter { it.batch.isOf(stashId, food) }
            val onScale = FoodOnScale(ofFood, held.sumOf { it.gramsLeft })
            val checked =
                if (!onScale.isLeftKnown) held.map { it.unchanged() }
                else
                    checkLeftovers(held, held.foodLeft(onScale), isThrownAway = false, meals, now)
                        .zip(held) { result, batch ->
                            val current = meals.suitedMealAt(batch.usePlans, now.time).id
                            if (batch.isEatenIn(current, eatenToday))
                                result.copy(loggedMealId = current)
                            else result
                        }
            checked.withoutThrownAway(onScale.thrownAway)
        }
}

private fun AssumedBatch.isEatenIn(
    mealId: MealId,
    entries: List<FoodDiaryEntryCommand.Create>,
): Boolean = entries.any { it.mealId == mealId && it.id in batch.taken }

private fun List<AssumedBatch>.foodLeft(onScale: FoodOnScale): FoodLeft {
    val newest = lastOrNull() ?: return FoodLeft.Nothing
    return if (onScale.difference == 0.0) FoodLeft.Everything
    else FoodLeft.Amount(newest.batch.snapshot.quantity.withWeight(onScale.found.grams))
}

/** Its use plan goes on, because nobody said how much is left. */
private fun AssumedBatch.unchanged() =
    CheckResult(batch, emptyList(), gramsLeft.grams, loggedMealId = null, startsNewSpread = false)

private fun List<CheckResult>.withoutThrownAway(grams: Double): List<CheckResult> =
    zip(takeOldestFirst(map { it.left.grams }, grams)) { checked, thrownAway ->
        checked.copy(left = (checked.left.grams - thrownAway).coerceAtLeast(0.0).grams)
    }
