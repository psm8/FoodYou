@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import kotlinx.serialization.Serializable

/** What the user chose for a purchase. Without [suitedMeals] every meal suits. */
@Serializable data class UseChoice(val period: UsePeriod, val suitedMeals: Set<MealId>)

/**
 * What the user chose once and later purchases use again: the last [useChoices] by food, and the
 * all-day meal for food without suited meals. [otherFoodMealId] is null for the meals by time of
 * day.
 */
data class EatingHabits(
    val useChoices: Map<FoodSnapshotId.Tracked, UseChoice> = emptyMap(),
    val otherFoodMealId: MealId? = null,
) {
    fun choiceFor(food: FoodSnapshotId): UseChoice? = useChoices[food.tracked]

    /** Null also when the chosen meal was deleted or no longer lasts all day. */
    fun otherFoodMealIn(mealPlan: MealPlan): Meal? =
        mealPlan.meals.find {
            it.id == otherFoodMealId && it.timeWindow == Meal.TimeWindow.AllDay
        }
}

/** The food itself, also for an untracked copy of it. */
internal val FoodSnapshotId.tracked: FoodSnapshotId.Tracked?
    get() =
        when (this) {
            is FoodSnapshotId.Tracked -> this
            is FoodSnapshotId.Anonymous -> trackedId
        }

private const val KILOCALORIES_WORTH_ASKING = 2000

/** Whether the user has to say how long this purchase lasts. */
fun MeasuredFoodSnapshot.needsUsePeriod(remembered: UseChoice?): Boolean {
    val energy = measuredNutritionFacts.energy.value ?: return false
    return remembered == null && energy.kilocalories > KILOCALORIES_WORTH_ASKING
}

sealed interface EatingHabitsCommand {
    /** The last choice for the same food wins. */
    data class Remember(val choices: List<Pair<FoodSnapshotId.Tracked, UseChoice>>) :
        EatingHabitsCommand

    data class Forget(val food: FoodSnapshotId.Tracked) : EatingHabitsCommand

    data class ChooseOtherFoodMeal(val mealId: MealId?) : EatingHabitsCommand
}

fun EatingHabits.decide(command: EatingHabitsCommand): List<EatingHabitsEvent> =
    when (command) {
        is EatingHabitsCommand.Remember ->
            command.choices
                .toMap()
                .filter { (food, choice) -> useChoices[food] != choice }
                .map { (food, choice) -> UseChoiceRememberedEvent(food, choice) }

        is EatingHabitsCommand.Forget ->
            if (command.food in useChoices) listOf(UseChoiceForgottenEvent(command.food))
            else emptyList()

        is EatingHabitsCommand.ChooseOtherFoodMeal ->
            if (command.mealId == otherFoodMealId) emptyList()
            else listOf(OtherFoodMealChosenEvent(command.mealId))
    }

fun EatingHabits.apply(event: EatingHabitsEvent): EatingHabits =
    when (event) {
        is UseChoiceRememberedEvent -> copy(useChoices = useChoices + (event.food to event.choice))
        is UseChoiceForgottenEvent -> copy(useChoices = useChoices - event.food)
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
