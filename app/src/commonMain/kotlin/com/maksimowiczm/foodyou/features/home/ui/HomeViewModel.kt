package com.maksimowiczm.foodyou.features.home.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.extension.observe
import com.maksimowiczm.foodyou.common.extension.observeDate
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryEntity
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryPayload
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.application.QuickFoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.activeMeal
import com.maksimowiczm.foodyou.preferences.domain.HomeCardsOrderPreference
import com.maksimowiczm.foodyou.preferences.domain.UserPreferencesRepository
import com.maksimowiczm.foodyou.preferences.domain.observe
import io.github.psm8.kcalibi.assumedeating.observeCurrentMeal
import io.github.psm8.kcalibi.dailygoal.DailyGoalService
import io.github.psm8.kcalibi.features.assumedeating.DayFood
import io.github.psm8.kcalibi.features.assumedeating.DayFoodQuery
import io.github.psm8.kcalibi.features.stash.stashCardUiState
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentialsRepository
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnectionRepository
import io.github.psm8.kcalibi.shopreceipts.ReceiptFoodService
import io.github.psm8.kcalibi.stash.application.StashService
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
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
    biedronkaConnectionRepository: BiedronkaConnectionRepository,
    receiptFoodService: ReceiptFoodService,
    clock: Clock,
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
            clock.observe(1.minutes),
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

    private val planAndCurrentMeal = observedMealPlan.flatMapLatest { mealPlan ->
        mealPlan.observeCurrentMeal(clock).map { mealPlan to it }
    }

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

    private val addedAndUnconfirmed =
        combine(receiptFoodService.observe(), clock.observeDate(1.minutes)) { food, today ->
            food.addedOn(today, TimeZone.currentSystemDefault()) to food.unconfirmedReceipts
        }

    // All receipts are read for it, which would hold up the screen.
    private val unmatchedLines =
        receiptFoodService.unmatchedLines.flowOn(Dispatchers.Default).onStart { emit(0) }

    val uiState =
        combine(
                profiles,
                appProfileManager.observeAppProfileId().filterNotNull(),
                date,
                activeMeal,
                planAndCurrentMeal,
            ) { profiles, selectedProfileId, date, activeMeal, (mealPlan, currentMeal) ->
                combine(
                    dayFoodQuery.observe(selectedProfileId, setOf(date, currentMeal.date)),
                    dailyGoalService.observeGoals(selectedProfileId),
                ) { foodByDate, dailyGoals ->
                    val dayFood = foodByDate.getValue(date)
                    val homeEntries = dayFood.logged
                    val mealIds = mealPlan.meals.map { it.id.value }.toSet()

                    val linkedMeals = mealPlan.meals.map { dayFood.inMeal(it) }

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
                        currentMeal =
                            foodByDate.getValue(currentMeal.date).inMeal(currentMeal.meal),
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
            .combine(biedronkaConnectionRepository.observe()) { state, connection ->
                state.copy(shopProblem = connection?.problem)
            }
            .combine(addedAndUnconfirmed) { state, (added, unconfirmed) ->
                state.copy(addedFromReceipts = added, unconfirmedReceipts = unconfirmed)
            }
            .combine(unmatchedLines) { state, lines -> state.copy(unmatchedLines = lines) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue =
                    HomeUiState(
                        date = clock.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
                    ),
            )

    private fun DayFood.inMeal(meal: Meal) =
        HomeMealState.Linked(
            id = meal.id,
            name = meal.name,
            foods =
                logged.filter { it.mealId == meal.id.value }.toFoodStates() +
                    assumed.filter { it.mealId == meal.id }.map(HomeFoodState::Assumed),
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
