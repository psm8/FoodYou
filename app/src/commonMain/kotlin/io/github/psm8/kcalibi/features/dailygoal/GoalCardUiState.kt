package io.github.psm8.kcalibi.features.dailygoal

import androidx.compose.runtime.*
import com.maksimowiczm.foodyou.common.domain.Energy
import com.maksimowiczm.foodyou.common.domain.EnergyUnit
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.sum
import com.maksimowiczm.foodyou.features.home.ui.HomeFoodState
import com.maksimowiczm.foodyou.features.home.ui.HomeUiState
import kotlin.math.roundToInt

/**
 * A day against its goal, rounded as shown, in the unit the user chose.
 *
 * @property total null when the calories of no food are known.
 * @property assumed the part of [total] that is assumed, null when none of it is known.
 * @property goal null without a goal.
 */
@Immutable
data class GoalCardUiState(val total: Int?, val assumed: Int?, val goal: Int?) {
    /** Below zero when the day is over its goal. */
    val left: Int?
        get() = if (goal == null || total == null) null else goal - total
}

/** Adds up the food on Home, so that the card always agrees with the meals below it. */
fun HomeUiState.goalCard(unit: EnergyUnit): GoalCardUiState {
    val foods = meals.flatMap { it.foods }
    return GoalCardUiState(
        total = foods.calories(unit),
        assumed = foods.filterIsInstance<HomeFoodState.Assumed>().calories(unit),
        goal = dailyGoals.goalOn(date)?.roundedIn(unit),
    )
}

/** Leaves out food without known calories, as the meal cards do. */
private fun List<HomeFoodState>.calories(unit: EnergyUnit): Int? =
    if (isEmpty()) 0
    else map { it.measuredNutritionFacts }.sum(NutritionFacts()).energy.value?.roundedIn(unit)

private fun Energy.roundedIn(unit: EnergyUnit): Int = toDouble(unit).roundToInt()
