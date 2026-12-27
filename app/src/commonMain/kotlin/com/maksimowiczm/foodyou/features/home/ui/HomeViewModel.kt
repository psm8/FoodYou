package com.maksimowiczm.foodyou.features.home.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.extension.observe
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryEntity
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryPayload
import com.maksimowiczm.foodyou.features.stash.stashCardUiState
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.application.QuickFoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.activeMeal
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentialsRepository
import com.maksimowiczm.foodyou.preferences.domain.HomeCardsOrderPreference
import com.maksimowiczm.foodyou.preferences.domain.UserPreferencesRepository
import com.maksimowiczm.foodyou.preferences.domain.observe
import com.maksimowiczm.foodyou.stash.application.StashService
import io.github.psm8.kcalibi.dailygoal.DailyGoalService
import io.github.psm8.kcalibi.features.assumedeating.DayFoodQuery
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

class HomeViewModel(
    mealPlanService: MealPlanService,
    private val appProfileManager: AppProfileManager,
    private val dayFoodQuery: DayFoodQuery,
    private val dailyGoalService: DailyGoalService,
    accountService: AccountService,
    private val foodDiaryService: FoodDiaryService,
    private val quickFoodDiaryService: QuickFoodDiaryService,
    stashService: StashService,
    preferencesRepository: UserPreferencesRepository,
    photoServerCredentialsRepository: PhotoServerCredentialsRepository,
) : ViewModel() {
    private val profiles =
        accountService.observe().filterNotNull().map { account -> account.profiles }

    private val observedMealPlan = mealPlanService.observe().filterNotNull()

    fun selectProfile(profileId: ProfileId) {
        viewModelScope.launch { appProfileManager.setAppProfileId(profileId) }
    }

    private val userDate = MutableStateFlow<LocalDate?>(null)
    private val userMealId = MutableStateFlow<MealId?>(null)

    private val dateTime =
        combine(
            Clock.System.observe(1.minutes),
            userDate,
        ) { realTime, userDate ->
            val realDateTime = realTime.toLocalDateTime(TimeZone.currentSystemDefault())
            if (userDate != null)
                LocalDateTime(
                    year = userDate.year,
                    month = userDate.month,
                    day = userDate.day,
                    hour = realDateTime.hour,
                    minute = realDateTime.minute,
                    second = realDateTime.second,
                    nanosecond = realDateTime.nanosecond,
                )
            else realDateTime
        }

    private val date = dateTime.map { it.date }.distinctUntilChanged()

    private val activeMeal =
        userMealId
            .flatMapLatest { mealId ->
                if (mealId == null)
                    combine(
                        observedMealPlan,
                        dateTime,
                    ) { mealPlan, date ->
                        mealPlan.activeMeal(date.time, 10.minutes)
                    }
                else
                    observedMealPlan.map { mealPlan ->
                        mealPlan.meals.firstOrNull { it.id == mealId }
                    }
            }
            // The clock ticks every minute, and the day's food must not be read again each time.
            .distinctUntilChanged()

    fun selectDate(date: LocalDate) {
        userDate.value = date
    }

    fun selectMeal(mealId: MealId?) {
        userMealId.value = mealId
    }

    private val stashCard =
        combine(
            stashService.observeStashes(),
            stashService.observeBatches(),
            ::stashCardUiState,
        )

    val uiState =
        combine(
                profiles,
                appProfileManager.observeAppProfileId().filterNotNull(),
                date,
                activeMeal,
                observedMealPlan,
            ) { profiles, selectedProfileId, date, activeMeal, mealPlan ->
                combine(
                    dayFoodQuery.observe(selectedProfileId, date),
                    dailyGoalService.observeGoals(selectedProfileId),
                ) { dayFood, dailyGoals ->
                    val homeEntries = dayFood.logged
                    val mealIds = mealPlan.meals.map { it.id.value }.toSet()

                    val linkedMeals =
                        mealPlan.meals.map { meal ->
                            HomeMealState.Linked(
                                id = meal.id,
                                name = meal.name,
                                foods =
                                    homeEntries
                                        .filter { it.mealId == meal.id.value }
                                        .toFoodStates() +
                                        dayFood.assumed
                                            .filter { it.mealId == meal.id }
                                            .map(HomeFoodState::Assumed),
                            )
                        }

                    val unlinkedFoods =
                        homeEntries
                            .filter { it.mealId == null || it.mealId !in mealIds }
                            .toFoodStates()

                    val meals =
                        if (unlinkedFoods.isNotEmpty())
                            linkedMeals + HomeMealState.Unlinked(foods = unlinkedFoods)
                        else linkedMeals

                    HomeUiState(
                        profiles = profiles,
                        selectedProfileId = selectedProfileId,
                        date = date,
                        meals = meals,
                        activeMealId = activeMeal?.id,
                        dailyGoals = dailyGoals,
                    )
                }
            }
            .flatMapLatest { it }
            .combine(preferencesRepository.observe<HomeCardsOrderPreference>()) { state, order ->
                state.copy(homeCardsOrder = order.homeCardsOrder)
            }
            .combine(stashCard) { state, stashCard -> state.copy(stashCard = stashCard) }
            .combine(photoServerCredentialsRepository.observe()) { state, credentials ->
                state.copy(hasPhotoServer = credentials != null)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue =
                    HomeUiState(
                        date =
                            Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
                    ),
            )

    private fun List<HomeEntryEntity>.toFoodStates() = map { entry ->
        when (val payload = entry.payload) {
            is HomeEntryPayload.FoodDiaryEntry ->
                HomeFoodState.FoodDiaryEntry(
                    id = HomeFoodState.Id.FoodDiary(FoodDiaryEntryId(entry.entryId)),
                    time = entry.time,
                    snapshot = payload.snapshot,
                )

            is HomeEntryPayload.QuickAdd ->
                HomeFoodState.QuickAdd(
                    id = HomeFoodState.Id.QuickAdd(QuickFoodDiaryEntryId(entry.entryId)),
                    time = entry.time,
                    name = payload.name,
                    measuredNutritionFacts = payload.nutritionFacts,
                )
        }
    }

    fun deleteFood(id: HomeFoodState.Id) {
        viewModelScope.launch {
            when (id) {
                is HomeFoodState.Id.FoodDiary ->
                    foodDiaryService.handle(
                        id.value,
                        FoodDiaryEntryCommand.Update { null },
                    )

                is HomeFoodState.Id.QuickAdd ->
                    quickFoodDiaryService.handle(
                        id.value,
                        QuickFoodDiaryEntryCommand.Update { null },
                    )
            }
        }
    }
}
