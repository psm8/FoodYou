package io.github.psm8.kcalibi.features.assumedeating

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.domain.BatchId
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.EatingHabits
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** @property otherFoodMeal gets food without suited meals. Null for the meals by time of day. */
@Immutable
data class UsePlanUiState(
    val meals: List<Meal>,
    val habits: EatingHabits,
    val otherFoodMeal: Meal?,
)

class UsePlanViewModel(
    private val assumedEatingService: AssumedEatingService,
    mealPlanService: MealPlanService,
) : ViewModel() {
    val uiState =
        combine(
                mealPlanService.observe().filterNotNull(),
                assumedEatingService.observeHabits(),
            ) { mealPlan, habits ->
                UsePlanUiState(mealPlan.meals, habits, habits.otherFoodMealIn(mealPlan))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue = null,
            )

    fun changeUsePlan(id: BatchId, period: UsePeriod?, suitedMeals: Set<MealId>) {
        viewModelScope.launch {
            assumedEatingService.changeUsePlan(id, period, suitedMeals, at = Clock.System.now())
        }
    }

    fun chooseOtherFoodMeal(id: MealId?) {
        viewModelScope.launch { assumedEatingService.chooseOtherFoodMeal(id) }
    }
}
