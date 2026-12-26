package com.maksimowiczm.foodyou.features.home

import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.HomeCard
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.account.domain.ProfileAddedEvent
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.features.diary.ActiveProfile
import com.maksimowiczm.foodyou.features.diary.NoReferences
import com.maksimowiczm.foodyou.features.home.integration.HomeDao
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryEntity
import com.maksimowiczm.foodyou.features.home.ui.HomeViewModel
import com.maksimowiczm.foodyou.features.photologging.FakeCredentialsRepository
import com.maksimowiczm.foodyou.features.photologging.credentials
import com.maksimowiczm.foodyou.features.stash.FakeBatchRepository
import com.maksimowiczm.foodyou.features.stash.FakeEventStore
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.application.QuickFoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryMealRepository
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealAddedEvent
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.preferences.domain.HomeCardsOrderPreference
import com.maksimowiczm.foodyou.preferences.domain.UserPreferences
import com.maksimowiczm.foodyou.preferences.domain.UserPreferencesRepository
import com.maksimowiczm.foodyou.stash.application.StashService
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.uuid.Uuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

class HomePhotoButtonTest {
    private val profile =
        Profile(
            name = "Me",
            avatar = Profile.Avatar.Predefined(Profile.Avatar.Predefined.Variant.Man),
        )
    private val photoServer = FakeCredentialsRepository()

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun photoButton_isShownOnlyWhileAServerIsSetUp() = runTest {
        val uiState = viewModel().uiState

        assertFalse(uiState.first { it.selectedProfile != null }.hasPhotoServer)

        photoServer.save(credentials())
        val _ = uiState.first { it.hasPhotoServer }

        photoServer.save(null)
        val _ = uiState.first { !it.hasPhotoServer }
    }

    private fun viewModel(): HomeViewModel {
        val meal = Meal(name = "Meal", timeWindow = Meal.TimeWindow.AllDay)
        val eventStore =
            FakeEventStore(
                "MealPlan" to MealAddedEvent(meal),
                "Account" to ProfileAddedEvent(profile),
            )
        val notifier = InMemoryEventNotifier()
        val accountService = AccountService(eventStore, notifier)
        return HomeViewModel(
            mealPlanService = MealPlanService(eventStore, notifier),
            appProfileManager = AppProfileManager(accountService, ActiveProfile(profile)),
            homeDao = NoEntries,
            accountService = accountService,
            foodDiaryService = FoodDiaryService(eventStore, notifier, NoReferences, NoReferences),
            quickFoodDiaryService = QuickFoodDiaryService(eventStore, notifier, NoMeals),
            stashService = StashService(eventStore, notifier, FakeBatchRepository()),
            preferencesRepository = DefaultPreferences,
            photoServerCredentialsRepository = photoServer,
        )
    }

    private object DefaultPreferences : UserPreferencesRepository {
        override fun observe(key: String) = flowOf(HomeCardsOrderPreference(HomeCard.entries))

        override suspend fun update(
            key: String,
            transform: (UserPreferences) -> UserPreferences,
        ) = error("Not used")
    }

    private object NoMeals : QuickFoodDiaryEntryMealRepository {
        override suspend fun findEntriesUsing(mealId: MealId) = emptyList<QuickFoodDiaryEntryId>()

        override suspend fun saveReference(diaryEntryId: QuickFoodDiaryEntryId, mealId: MealId) =
            Unit

        override suspend fun removeReference(entryId: QuickFoodDiaryEntryId) = Unit
    }

    private object NoEntries : HomeDao() {
        override fun observeEntries(profileId: Uuid, date: LocalDate) =
            flowOf(emptyList<HomeEntryEntity>())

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
}
