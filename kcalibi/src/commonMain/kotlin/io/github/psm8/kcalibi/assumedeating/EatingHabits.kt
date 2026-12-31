@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.common.domain.Energy
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.kilocalories
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import io.github.psm8.kcalibi.stash.domain.Batch
import io.github.psm8.kcalibi.tracked
import kotlinx.serialization.Serializable

/**
 * What the user chose for a food. Null is not chosen, and with no [suitedMeals] every meal suits.
 */
@Serializable
data class ChosenPlan(val period: UsePeriod? = null, val suitedMeals: Set<MealId>? = null) {
    /** Takes what is not chosen here from the [earlier] choice. */
    fun or(earlier: ChosenPlan) =
        ChosenPlan(period ?: earlier.period, suitedMeals ?: earlier.suitedMeals)
}

/**
 * What the user chose once and later purchases use again: the last [chosenPlans] by food, and the
 * all-day meal for food without suited meals. [otherFoodMealId] is null for the meals by time of
 * day.
 */
data class EatingHabits(
    val chosenPlans: Map<FoodSnapshotId.Tracked, ChosenPlan> = emptyMap(),
    val otherFoodMealId: MealId? = null,
) {
    fun choiceFor(food: FoodSnapshotId): ChosenPlan = chosenPlans[food.tracked] ?: ChosenPlan()

    /** These habits after the user chose [choice] for the [food]. */
    fun choosing(food: FoodSnapshotId, choice: ChosenPlan): EatingHabits {
        val id = food.tracked
        if (id == null || choice == ChosenPlan()) return this
        return copy(chosenPlans = chosenPlans + (id to choice.or(choiceFor(id))))
    }

    /** Null also when the chosen meal was deleted or no longer lasts all day. */
    fun otherFoodMealIn(mealPlan: MealPlan): Meal? =
        mealPlan.meals.find {
            it.id == otherFoodMealId && it.timeWindow == Meal.TimeWindow.AllDay
        }
}

private val energyWorthAsking = 2000.kilocalories

/**
 * Whether the user has to say how long this purchase lasts: it has more calories than the goal of
 * the day, or than a usual day when there is no goal.
 */
fun MeasuredFoodSnapshot.needsUsePeriod(remembered: ChosenPlan, dailyGoal: Energy?): Boolean {
    val energy = measuredNutritionFacts.energy.value ?: return false
    return remembered.period == null && energy > (dailyGoal ?: energyWorthAsking)
}

/**
 * As for a purchase, but for what is left. A batch whose [usePlan] has a last day keeps it, also
 * when its food was corrected to one without a remembered choice.
 */
fun Batch.needsUsePeriod(
    usePlan: UsePlan?,
    remembered: ChosenPlan,
    dailyGoal: Energy?,
): Boolean =
    usePlan?.lastDay == null &&
        snapshot.copy(quantity = amountLeft).needsUsePeriod(remembered, dailyGoal)

sealed interface EatingHabitsCommand {
    /** Choices in the order they were made. */
    data class Remember(val choices: List<Pair<FoodSnapshotId, ChosenPlan>>) : EatingHabitsCommand

    data class Forget(val food: FoodSnapshotId.Tracked) : EatingHabitsCommand

    data class ChooseOtherFoodMeal(val mealId: MealId?) : EatingHabitsCommand
}

fun EatingHabits.decide(command: EatingHabitsCommand): List<EatingHabitsEvent> =
    when (command) {
        is EatingHabitsCommand.Remember ->
            command.choices
                .fold(this) { habits, (food, choice) -> habits.choosing(food, choice) }
                .chosenPlans
                .filter { (food, choice) -> chosenPlans[food] != choice }
                .map { (food, choice) -> ChosenPlanRememberedEvent(food, choice) }

        is EatingHabitsCommand.Forget ->
            if (command.food in chosenPlans) listOf(ChosenPlanForgottenEvent(command.food))
            else emptyList()

        is EatingHabitsCommand.ChooseOtherFoodMeal ->
            if (command.mealId == otherFoodMealId) emptyList()
            else listOf(OtherFoodMealChosenEvent(command.mealId))
    }

fun EatingHabits.apply(event: EatingHabitsEvent): EatingHabits =
    when (event) {
        is ChosenPlanRememberedEvent ->
            copy(chosenPlans = chosenPlans + (event.food to event.choice))
        is ChosenPlanForgottenEvent -> copy(chosenPlans = chosenPlans - event.food)
        is OtherFoodMealChosenEvent -> copy(otherFoodMealId = event.mealId)
    }

fun Iterable<EatingHabitsEvent>.toEatingHabits(): EatingHabits =
    fold(EatingHabits()) { habits, event -> habits.apply(event) }

val eatingHabitsDecider =
    Decider<EatingHabitsCommand, EatingHabitsEvent, EatingHabits>(
        decide = { command, state -> state.decide(command) },
        evolve = { state, event -> state.apply(event) },
        initialState = EatingHabits(),
    )
