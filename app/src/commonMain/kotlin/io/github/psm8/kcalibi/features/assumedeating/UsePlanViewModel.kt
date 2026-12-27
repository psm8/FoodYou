package io.github.psm8.kcalibi.features.assumedeating

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.domain.BatchId
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.EatingHabits
import io.github.psm8.kcalibi.assumedeating.UseChoice
import io.github.psm8.kcalibi.dailygoal.DailyGoalService
import io.github.psm8.kcalibi.dailygoal.DailyGoals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * @property otherFoodMeal gets food without suited meals. Null for the meals by time of day.
 * @property dailyGoals of the first profile, because assumed food counts for it.
 */
@Immutable
data class UsePlanUiState(
    val meals: List<Meal>,
    val habits: EatingHabits,
    val otherFoodMeal: Meal?,
    val dailyGoals: DailyGoals,
)

class UsePlanViewModel(
    private val assumedEatingService: AssumedEatingService,
    mealPlanService: MealPlanService,
    accountService: AccountService,
    dailyGoalService: DailyGoalService,
) : ViewModel() {
    private val dailyGoals =
        accountService
            .observe()
            .map { it?.profiles?.firstOrNull()?.id }
            .distinctUntilChanged()
            .flatMapLatest { profileId ->
                if (profileId == null) flowOf(DailyGoals())
                else dailyGoalService.observeGoals(profileId)
            }

    val uiState =
        combine(
                mealPlanService.observe().filterNotNull(),
                assumedEatingService.observeHabits(),
                dailyGoals,
            ) { mealPlan, habits, dailyGoals ->
                UsePlanUiState(
                    mealPlan.meals,
                    habits,
                    habits.otherFoodMealIn(mealPlan),
                    dailyGoals,
                )
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue = null,
            )

    fun changeUsePlan(id: BatchId, choice: UseChoice) {
        viewModelScope.launch {
            assumedEatingService.changeUsePlan(id, choice, at = Clock.System.now())
        }
    }

    fun chooseOtherFoodMeal(id: MealId?) {
        viewModelScope.launch { assumedEatingService.chooseOtherFoodMeal(id) }
    }
}
