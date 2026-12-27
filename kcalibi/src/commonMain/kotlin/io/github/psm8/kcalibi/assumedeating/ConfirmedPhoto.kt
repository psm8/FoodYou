@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.application.NewDiaryEntry
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.food
import com.maksimowiczm.foodyou.stash.domain.withWeight
import kotlin.math.abs
import kotlinx.datetime.LocalDateTime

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

/** Less than this between the scale and the stash is inaccuracy and not food. */
val scaleTolerance = 5.grams

/**
 * Checks the food on the [photos] against the [batches] with food left, oldest first. Photos of the
 * same food in one stash are different food, so their weights are added up, in any order. Food that
 * was thrown away is not logged.
 */
internal fun checkPhotos(
    photos: List<ConfirmedPhoto.InStash>,
    batches: List<AssumedBatch>,
    meals: AssumedMeals,
    now: LocalDateTime,
): List<CheckResult> =
    photos
        .groupBy { it.stashId to it.food.id.food }
        .flatMap { (key, ofFood) ->
            val (stashId, food) = key
            val held = batches.filter {
                it.batch.stashId == stashId && it.batch.snapshot.id.food == food
            }
            val thrownAway = ofFood.filterIsInstance<ConfirmedPhoto.ThrownAway>().sumOfGrams()
            val left = ofFood.filterIsInstance<ConfirmedPhoto.Left>()
            val checked =
                if (left.isEmpty()) held.map { it.unchanged() }
                else {
                    // What was thrown away was still there, so it does not count as eaten.
                    val found = left.sumOfGrams() + thrownAway
                    checkLeftovers(held, held.foodLeft(found), isThrownAway = false, meals, now)
                }
            checked.withoutThrownAway(thrownAway)
        }

private fun List<ConfirmedPhoto.InStash>.sumOfGrams(): Double = sumOf { it.food.grams }

private fun List<AssumedBatch>.foodLeft(found: Double): FoodLeft {
    val newest = lastOrNull() ?: return FoodLeft.Nothing
    val isAsExpected = abs(found - sumOf { it.gramsLeft }) < scaleTolerance.grams
    return if (isAsExpected) FoodLeft.Everything
    else FoodLeft.Amount(newest.batch.snapshot.quantity.withWeight(found.grams))
}

/** Its use plan goes on, because nobody said how much is left. */
private fun AssumedBatch.unchanged() =
    CheckResult(batch, emptyList(), gramsLeft.grams, loggedMealId = null, startsNewSpread = false)

private fun List<CheckResult>.withoutThrownAway(grams: Double): List<CheckResult> =
    zip(takeOldestFirst(map { it.left.grams }, grams)) { checked, thrownAway ->
        checked.copy(left = (checked.left.grams - thrownAway).coerceAtLeast(0.0).grams)
    }
