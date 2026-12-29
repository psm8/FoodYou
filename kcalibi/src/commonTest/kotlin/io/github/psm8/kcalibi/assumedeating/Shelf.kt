package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.toCommands
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** All batches of one food, oldest first, changed by the same commands as in the app. */
internal class Shelf(val meals: AssumedMeals) {
    private val stashId = StashId()
    private val profileId = ProfileId()

    var batches = emptyList<AssumedBatch>()
        private set

    /** What checks and settled days have logged. */
    val logged = mutableListOf<EatenPortion>()

    fun mealOf(id: MealId): Meal = meals.mealPlan.meals.single { it.id == id }

    /** Without a [period] the batch gets no use plan. */
    fun add(
        quantity: FoodSnapshotQuantity,
        at: String,
        period: UsePeriod? = UsePeriod.OneMeal,
        vararg suited: Meal,
    ) {
        val batch = Batch(BatchId(), stashId, food("Food", quantity), addedAt = instant(at))
        batches += AssumedBatch(batch, usePlans = emptyList(), skips = emptySet())
        val choice = ChosenPlan(period, suited.map { it.id }.toSet())
        if (period != null) changePlan(at, choice, batches.lastIndex)
    }

    fun changePlan(at: String, choice: ChosenPlan, batch: Int = 0) =
        change(batch) {
            it.plan(
                UsePlanCommand.SetPlan(
                    it.batch.id,
                    it.batch.addedAt,
                    instant(at),
                    TimeZone.UTC,
                    choice,
                )
            )
        }

    /** Skips by day of January 2026. */
    fun skip(skipped: Pair<Int, Meal>) =
        skip(batch = 0, Skip(LocalDate(2026, 1, skipped.first), skipped.second.id))

    fun skip(batch: Int, skip: Skip) = change(batch) { it.copy(skips = it.skips + skip) }

    fun undoSkip(skipped: Pair<Int, Meal>) =
        change(0) {
            it.copy(skips = it.skips - Skip(LocalDate(2026, 1, skipped.first), skipped.second.id))
        }

    fun eat(batch: Int, grams: Double) =
        change(batch) {
            it.copy(batch = it.batch.eat(FoodDiaryEntryId(), grams))
        }

    fun check(at: String, left: FoodLeft, isThrownAway: Boolean = false): List<CheckResult> {
        val open = batches.filterNot { it.batch.isClosed }
        val checked = checkLeftovers(open, left, isThrownAway, meals, LocalDateTime.parse(at))
        store(checked) { check ->
            UsePlanCommand.Restart(check.batch.id, instant(at), TimeZone.UTC, check.loggedMealId)
        }
        return checked
    }

    fun logSettledDays(at: String) {
        val today = LocalDateTime.parse(at).date
        val open = batches.filterNot { it.batch.isClosed }
        store(logSettledDays(open, meals, today)) {
            UsePlanCommand.LogSettledDays(it.batch.id, firstRecentDay(today))
        }
    }

    private fun store(checked: List<CheckResult>, changePlan: (CheckResult) -> UsePlanCommand) =
        checked.forEach { result ->
            logged += result.eaten
            change(batches.indexOfFirst { it.batch.id == result.batch.id }) {
                it.after(result).plan(changePlan(result))
            }
        }

    private fun AssumedBatch.after(check: CheckResult): AssumedBatch {
        val changed =
            check.toBatchCheck(profileId, TimeZone.UTC, isTracked = true).toCommands().fold(
                batch
            ) { batch, command ->
                batch.after(command)
            }
        return copy(batch = changed)
    }

    fun portions(): List<AssumedPortion> = batches.flatMap { portionsOf(it) }

    fun portionsOf(batch: AssumedBatch): List<AssumedPortion> =
        assumedPortions(batch, meals, LocalDate(2025, 1, 1)..LocalDate(2028, 1, 1))

    private fun change(batch: Int, transform: (AssumedBatch) -> AssumedBatch) {
        batches = batches.mapIndexed { i, it -> if (i == batch) transform(it) else it }
    }

    private fun AssumedBatch.plan(command: UsePlanCommand) =
        copy(usePlans = usePlans.decide(command).fold(usePlans, UsePlans::apply))

    private fun instant(at: String) = LocalDateTime.parse(at).toInstant(TimeZone.UTC)
}

/** Equal up to rounding: what is left is divided again after some of it was logged. */
internal fun assertSamePortions(
    expected: List<AssumedPortion>,
    actual: List<AssumedPortion>,
    message: String? = null,
) {
    fun List<AssumedPortion>.meals() = map { Triple(it.batchId, it.date, it.mealId) }
    assertEquals(expected.meals(), actual.meals(), message)
    expected.zip(actual).forEach { (one, other) ->
        assertEquals(one.food.grams, other.food.grams, 0.01, message)
    }
}
