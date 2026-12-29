package io.github.psm8.kcalibi.features.assumedeating

import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.AccountCommand
import com.maksimowiczm.foodyou.account.domain.HomeCard
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.common.domain.Language
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutrientValue.Companion.toNutrientValue
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.sum
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.kilocalories
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.features.diary.ActiveProfile
import com.maksimowiczm.foodyou.features.diary.NoReferences
import com.maksimowiczm.foodyou.features.home.integration.HomeDao
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryEntity
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryPayload
import com.maksimowiczm.foodyou.features.home.ui.HomeFoodState
import com.maksimowiczm.foodyou.features.home.ui.HomeMealState
import com.maksimowiczm.foodyou.features.home.ui.HomeViewModel
import com.maksimowiczm.foodyou.features.photologging.FakeCredentialsRepository
import com.maksimowiczm.foodyou.features.stash.AddToStashViewModel
import com.maksimowiczm.foodyou.features.stash.FakeBatchRepository
import com.maksimowiczm.foodyou.features.stash.FakeEventStore
import com.maksimowiczm.foodyou.features.stash.StashListViewModel
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.application.QuickFoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryMealRepository
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlanCommand
import com.maksimowiczm.foodyou.preferences.domain.HomeCardsOrderPreference
import com.maksimowiczm.foodyou.preferences.domain.UserPreferences
import com.maksimowiczm.foodyou.preferences.domain.UserPreferencesRepository
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.ChosenPlan
import io.github.psm8.kcalibi.assumedeating.Purchase
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

class AssumedFoodOnScreensTest {
    private val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
    private val first = profile("First")
    private val second = profile("Second")

    private val eventStore = FakeEventStore()
    private val notifier = InMemoryEventNotifier()
    private val homeDao = FakeHomeDao()
    private val stashService = StashService(eventStore, notifier, FakeBatchRepository())
    private val mealPlanService = MealPlanService(eventStore, notifier)
    private val accountService = AccountService(eventStore, notifier)
    private val assumedEatingService =
        AssumedEatingService(
            eventStore,
            notifier,
            stashService,
            mealPlanService,
            accountService,
            FoodDiaryService(eventStore, notifier, NoReferences, NoReferences),
        )

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun home_saladAdded_countsInTheMealNextToLoggedFood() = runScreenTest {
        homeDao.entries.value = listOf(loggedToday(first, salad(50)))

        AddToStashViewModel(stashService, assumedEatingService)
            .add(Purchase(salad(300), lastChoice = ChosenPlan()), stashId = null)

        val meal = mealOnHome(first)
        assertEquals(
            listOf(salad(300)),
            meal.foods.filterIsInstance<HomeFoodState.Assumed>().map { it.portion.food },
        )
        assertEquals(350.0, meal.kilocalories)
    }

    @Test
    fun home_allAssumedFoodSkipped_leavesLoggedFoodUntilItIsUndone() = runScreenTest {
        homeDao.entries.value = listOf(loggedToday(first, salad(50)))
        addAssumed(salad(300))
        addAssumed(salad(200))
        val portions =
            mealOnHome(first).foods.filterIsInstance<HomeFoodState.Assumed>().map { it.portion }
        val viewModel = SkipViewModel(assumedEatingService)

        viewModel.skip(portions)
        val skipped = viewModel.skippedUiEvent.first()
        assertEquals(50.0, mealOnHome(first).kilocalories)

        viewModel.undoSkip(skipped)
        assertEquals(550.0, mealOnHome(first).kilocalories)
    }

    @Test
    fun home_ofTheSecondProfile_showsOnlyItsLoggedFood() = runScreenTest {
        homeDao.entries.value = listOf(loggedToday(second, salad(50)))

        addAssumed(salad(300))

        assertEquals(50.0, mealOnHome(second).kilocalories)
    }

    @Test
    fun stashList_marksOnlyFoodWithAUsePlanInItsOwnStash() = runScreenTest {
        val work = StashId()
        stashService.addFoods(listOf(salad(100)), stashId = null, Clock.System.now())
        addAssumed(salad(300))

        stashService.handle(StashListCommand.Create(work, "Work"))
        addAssumed(salad(500), work)

        val stashes =
            StashListViewModel(stashService, assumedEatingService).stashes.first { it != null }!!

        val (plain, assumedAtHome, assumedAtWork) = stashService.observeBatches().first()
        assertEquals(
            listOf(listOf(plain, assumedAtHome), listOf(assumedAtWork)),
            stashes.map { it.batches },
        )
        assertEquals(
            listOf(setOf(assumedAtHome.id), setOf(assumedAtWork.id)),
            stashes.map { it.usePlans.keys },
        )
    }

    @Test
    fun home_whileTheClockTicks_readsTheDaysFoodOnce() = runScreenTest {
        val viewModel = homeViewModel(first)
        backgroundScope.launch { viewModel.uiState.collect {} }

        advanceTimeBy(10.minutes)

        assertEquals(1, homeDao.reads)
        viewModel.viewModelScope.cancel()
    }

    private suspend fun addAssumed(food: MeasuredFoodSnapshot, stashId: StashId? = null) =
        assumedEatingService.addFoods(
            listOf(Purchase(food, lastChoice = ChosenPlan())),
            stashId,
            Clock.System.now(),
        )

    private fun runScreenTest(block: suspend TestScope.() -> Unit) = runTest {
        mealPlanService.handle(MealPlanCommand.Initialize(Language.English, listOf(snacks)))
        accountService.handle(AccountCommand.AddProfile(first))
        accountService.handle(AccountCommand.AddProfile(second))
        block()
    }

    private fun homeViewModel(profile: Profile) =
        HomeViewModel(
            mealPlanService = mealPlanService,
            appProfileManager = AppProfileManager(accountService, ActiveProfile(profile)),
            dayFoodQuery = DayFoodQuery(homeDao, assumedEatingService),
            accountService = accountService,
            foodDiaryService = FoodDiaryService(eventStore, notifier, NoReferences, NoReferences),
            quickFoodDiaryService = QuickFoodDiaryService(eventStore, notifier, NoQuickReferences),
            stashService = stashService,
            preferencesRepository = DefaultCardsOrder,
            photoServerCredentialsRepository = FakeCredentialsRepository(),
        )

    private suspend fun mealOnHome(profile: Profile): HomeMealState {
        val viewModel = homeViewModel(profile)
        val state = viewModel.uiState.first { it.meals.isNotEmpty() }
        // Its clock would keep the test running.
        viewModel.viewModelScope.cancel()
        return state.meals.single()
    }

    private val HomeMealState.kilocalories: Double?
        get() = foods.map { it.measuredNutritionFacts }.sum().energy.value?.kilocalories

    private fun loggedToday(profile: Profile, food: MeasuredFoodSnapshot) =
        HomeEntryEntity(
            entryId = Uuid.random(),
            profileId = profile.id.value,
            mealId = snacks.id.value,
            date = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date,
            time = LocalTime(12, 0),
            payload = HomeEntryPayload.FoodDiaryEntry(food),
        )

    /** One kilocalorie per gram. */
    private fun salad(grams: Int) =
        MeasuredFoodSnapshot(
            TrackedLeafFoodSnapshot(
                id = FoodSnapshotId.OpenFoodFacts("123"),
                name = FoodName(fallback = "Salad"),
                brand = null,
                image = null,
                nutritionFacts = NutritionFacts(energy = 100.kilocalories.toNutrientValue()),
            ),
            FoodSnapshotQuantity.Weight(grams.grams, null, null),
        )

    private fun profile(name: String) =
        Profile(
            name = name,
            avatar = Profile.Avatar.Predefined(Profile.Avatar.Predefined.Variant.Man),
        )
}

private object DefaultCardsOrder : UserPreferencesRepository {
    override fun observe(key: String): Flow<UserPreferences> =
        flowOf(HomeCardsOrderPreference(HomeCard.defaultOrder))

    override suspend fun update(key: String, transform: (UserPreferences) -> UserPreferences) =
        error("Not used")
}

private object NoQuickReferences : QuickFoodDiaryEntryMealRepository {
    override suspend fun findEntriesUsing(mealId: MealId) = emptyList<QuickFoodDiaryEntryId>()

    override suspend fun saveReference(diaryEntryId: QuickFoodDiaryEntryId, mealId: MealId) = Unit

    override suspend fun removeReference(entryId: QuickFoodDiaryEntryId) = Unit
}

/** Holds [entries]. Nothing is written through it here. */
private class FakeHomeDao : HomeDao() {
    val entries = MutableStateFlow(emptyList<HomeEntryEntity>())

    var reads = 0

    override fun observeEntries(profileId: Uuid, date: LocalDate): Flow<List<HomeEntryEntity>> {
        reads++
        return entries.map { entries ->
            entries.filter { it.profileId == profileId && it.date == date }
        }
    }

    override suspend fun loadLatest(profileId: Uuid, limit: Int) = error("Not used")

    override suspend fun insertAll(entities: List<HomeEntryEntity>) = error("Not used")

    override suspend fun findAllById(entryId: Uuid) = error("Not used")

    override suspend fun updateAll(entities: List<HomeEntryEntity>) = error("Not used")

    override suspend fun delete(entryId: Uuid) = error("Not used")

    override suspend fun updateTimestamp(entryId: Uuid, date: LocalDate, time: LocalTime) =
        error("Not used")

    override suspend fun updateMealId(entryId: Uuid, mealId: Uuid?) = error("Not used")

    override suspend fun clearMealId(entryId: Uuid) = error("Not used")
}
