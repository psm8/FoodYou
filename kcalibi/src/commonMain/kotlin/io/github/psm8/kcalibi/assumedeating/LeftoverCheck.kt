@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import io.github.psm8.kcalibi.stash.domain.Batch
import io.github.psm8.kcalibi.stash.domain.BatchCheck
import io.github.psm8.kcalibi.stash.domain.StashId
import io.github.psm8.kcalibi.stash.domain.negligibleWeight
import io.github.psm8.kcalibi.stash.domain.withWeight
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.serialization.Serializable

/** How much of a food is really left. */
@Serializable
sealed interface FoodLeft {
    /** Nothing was eaten. No amount, so that food logged in the meantime stays logged. */
    @Serializable data object Everything : FoodLeft

    @Serializable data object Nothing : FoodLeft

    @Serializable data class Amount(val quantity: FoodSnapshotQuantity) : FoodLeft
}

/**
 * What the user says about a food: [left] of all its batches in the stash with [stashId]. What is
 * gone was eaten, unless it [isThrownAway].
 */
data class FoodCheck(
    val stashId: StashId,
    val food: FoodSnapshotId,
    val left: FoodLeft,
    val isThrownAway: Boolean,
)

/** Food a leftover check or a settled day logs in the diary. */
internal data class EatenPortion(
    val food: MeasuredFoodSnapshot,
    val time: LocalDateTime,
    val mealId: MealId,
)

/**
 * One batch after a leftover check or after its settled days were logged. [loggedMealId] is the
 * current meal when food was logged for it before it was over. What is left is spread anew if
 * [startsNewSpread].
 */
internal data class CheckResult(
    val batch: Batch,
    val eaten: List<EatenPortion>,
    val left: Weight,
    val loggedMealId: MealId?,
    val startsNewSpread: Boolean = true,
)

internal fun CheckResult.toBatchCheck(
    profileId: ProfileId,
    timeZone: TimeZone,
    isTracked: Boolean,
): BatchCheck {
    val entries = eaten.map { (food, time, mealId) ->
        FoodDiaryEntryCommand.Create(
            id = FoodDiaryEntryId(),
            profileIds = setOf(profileId),
            snapshot = if (isTracked) food else food.anonymize(),
            mealId = mealId,
            entryTimestamp = time.toInstant(timeZone),
        )
    }
    return BatchCheck(batch, entries, left)
}

private const val RECENT_DAYS = 7

/** The days before this one are settled. */
internal fun firstRecentDay(today: LocalDate): LocalDate =
    today.minus(RECENT_DAYS, DateTimeUnit.DAY)

/**
 * Logs the portions of settled days where they counted and leaves the rest of each batch as it is.
 * They are untracked copies, because later changes to the food must not change a settled day.
 */
internal fun logSettledDays(
    batches: List<AssumedBatch>,
    meals: AssumedMeals,
    today: LocalDate,
): List<CheckResult> = batches.map { batch ->
    val old = batch.portionsBefore(firstRecentDay(today), meals)
    val left = batch.gramsLeft - old.sumOf { it.food.grams }
    CheckResult(batch.batch, old, left.coerceAtLeast(0.0).grams, loggedMealId = null)
}

/**
 * Compares [left] with what the [batches] of one food in one stash hold, oldest first. What is gone
 * comes from the oldest batches. What is more than expected is added to the newest one.
 *
 * What is gone is spread evenly over the suited meals that ended since the last check, without the
 * skipped ones, because the user said that nothing was eaten there. When no such meal is left, it
 * was eaten in the current one. Food without a use plan always counts there, which happens only in
 * a check before [AssumedEatingService.planFoodWithoutUsePlan] has run.
 *
 * The portions of settled days are logged where they counted, whatever is left.
 */
internal fun checkLeftovers(
    batches: List<AssumedBatch>,
    left: FoodLeft,
    isThrownAway: Boolean,
    meals: AssumedMeals,
    now: LocalDateTime,
): List<CheckResult> {
    val firstDay = firstRecentDay(now.date)
    val settledDaysLogged = logSettledDays(batches, meals, now.date)
    val expected = settledDaysLogged.map { it.left.grams }
    val found =
        when (left) {
            FoodLeft.Everything -> batches.sumOf { it.gramsLeft }
            FoodLeft.Nothing -> 0.0
            is FoodLeft.Amount -> left.quantity.absoluteQuantity.forceWeight().grams
        }

    val gone = takeOldestFirst(expected, expected.sum() - found)
    val surplus = (found - expected.sum()).coerceAtLeast(0.0)

    return batches.mapIndexed { index, batch ->
        val isEaten = !isThrownAway && gone[index] > negligibleWeight.grams
        val ended = if (isEaten) batch.mealsToLog(firstDay, meals, now) else emptyList()
        val current =
            meals.suitedMealAt(batch.usePlans, now.time).takeIf { isEaten && ended.isEmpty() }
        val eaten =
            if (current != null) listOf(batch.portion(gone[index], now, current))
            else ended.map { batch.portion(gone[index] / ended.size, it.time, it.meal) }
        val added = if (index == batches.lastIndex) surplus else 0.0

        CheckResult(
            batch = batch.batch,
            eaten = settledDaysLogged[index].eaten + eaten,
            left = (expected[index] - gone[index] + added).coerceAtLeast(0.0).grams,
            loggedMealId = current?.id,
        )
    }
}

/** What each batch gives of [total], when they hold these [grams]. */
internal fun takeOldestFirst(grams: List<Double>, total: Double): List<Double> {
    var needed = total.coerceAtLeast(0.0)
    return grams.map { held ->
        minOf(needed, held.coerceAtLeast(0.0)).also { taken -> needed -= taken }
    }
}

private fun AssumedBatch.portionsBefore(
    day: LocalDate,
    meals: AssumedMeals,
): List<EatenPortion> {
    val start = usePlans.firstOrNull()?.start ?: return emptyList()
    val days = start.date..day.minus(1, DateTimeUnit.DAY)
    return assumedPortions(this, meals, days).map { portion ->
        val meal = meals.mealPlan.meals.first { it.id == portion.mealId }
        EatenPortion(portion.food.anonymize(), MealOnDay(portion.date, meal).time, meal.id)
    }
}

private fun AssumedBatch.mealsToLog(
    firstDay: LocalDate,
    meals: AssumedMeals,
    now: LocalDateTime,
): List<MealOnDay> {
    // After travelling west a settled day can be a recent one again.
    val firstDayToLog = maxOf(firstDay, usePlans.firstOrNull()?.loggedBefore ?: firstDay)
    return meals.endedMeals(usePlans, firstDayToLog, now).filterNot {
        Skip(it.date, it.meal.id) in skips
    }
}

private fun AssumedBatch.portion(grams: Double, time: LocalDateTime, meal: Meal): EatenPortion {
    val quantity = batch.snapshot.quantity.withWeight(grams.grams)
    return EatenPortion(batch.snapshot.copy(quantity = quantity), time, meal.id)
}

internal val AssumedBatch.gramsLeft: Double
    get() = batch.gramsLeft

internal val Batch.gramsLeft: Double
    get() = amountLeft.absoluteQuantity.forceWeight().grams

internal val MeasuredFoodSnapshot.grams: Double
    get() = quantity.absoluteQuantity.forceWeight().grams

/** When the meal starts, or noon when it lasts all day. */
private val MealOnDay.time: LocalDateTime
    get() =
        when (val window = meal.timeWindow) {
            Meal.TimeWindow.AllDay -> LocalDateTime(date, LocalTime(12, 0))
            is Meal.TimeWindow.Range -> LocalDateTime(date, window.start)
        }
