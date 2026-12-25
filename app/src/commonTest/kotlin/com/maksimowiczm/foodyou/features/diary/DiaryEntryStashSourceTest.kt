package com.maksimowiczm.foodyou.features.diary

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.account.domain.ProfileAddedEvent
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.features.stash.FakeBatchRepository
import com.maksimowiczm.foodyou.features.stash.FakeEventStore
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCompositionRepository
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCreatedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryMealRepository
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntrySnapshotChangedEntryEvent
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealAddedEvent
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.BatchAmountTakenEvent
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import com.maksimowiczm.foodyou.stash.domain.StashSource
import com.maksimowiczm.foodyou.stash.domain.StashSourceChosenEvent
import com.maksimowiczm.foodyou.userproduct.domain.UserProduct
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import com.maksimowiczm.foodyou.userproduct.domain.toSnapshot
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate

/** The stash decides from the source, so it has to be stored before the diary entry. */
class DiaryEntryStashSourceTest {
    private val profile =
        Profile(
            name = "Me",
            avatar = Profile.Avatar.Predefined(Profile.Avatar.Predefined.Variant.Man),
        )
    private val meal = Meal(name = "Lunch", timeWindow = Meal.TimeWindow.AllDay)
    private val monday = Instant.parse("2026-01-05T12:00:00Z")
    private val friday = Instant.parse("2026-01-09T12:00:00Z")
    private val home = StashSource.FromStash(StashId())
    private val work = StashSource.FromStash(StashId())
    private val bread =
        UserProduct(
            id = UserProductId(),
            name = FoodName(fallback = "Bread"),
            brand = null,
            barcode = null,
            note = null,
            image = null,
            nutritionFacts = NutritionFacts(),
            servingQuantity = null,
            packageQuantity = null,
            isLiquid = false,
        )

    private val eventStore =
        FakeEventStore(
            "Account" to ProfileAddedEvent(profile),
            "MealPlan" to MealAddedEvent(meal),
        )
    private val notifier = InMemoryEventNotifier()
    private val stashService = StashService(eventStore, notifier, FakeBatchRepository())
    private val diaryService = FoodDiaryService(eventStore, notifier, NoReferences, NoReferences)
    private val accountService = AccountService(eventStore, notifier)
    private val mealPlanService = MealPlanService(eventStore, notifier)

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun create_sourceChosen_storesItBeforeTheEntry() = runTest {
        addBread(home, monday)
        val viewModel = addViewModel()

        viewModel.choose(StashSource.NotFromStash)
        viewModel.create(bread, AbsoluteQuantity.Weight(200.grams), isTracked = true)
        val id = viewModel.createdUiEvent.first().entryId

        val (chosen, created) = eventStore.stored.takeLast(2)
        assertEquals(StashSourceChosenEvent(id, StashSource.NotFromStash, emptySet()), chosen)
        assertEquals(id, (created as FoodDiaryEntryCreatedEntryEvent).diaryEntryId)
    }

    @Test
    fun create_chosenStashBoughtAfterTheEntry_storesNotFromStash() = runTest {
        addBread(home, monday)
        addBread(work, friday)
        val viewModel = addViewModel()

        viewModel.choose(work)
        viewModel.selectDate(LocalDate(2026, 1, 7))
        viewModel.create(bread, AbsoluteQuantity.Weight(200.grams), isTracked = true)
        val _ = viewModel.createdUiEvent.first()

        assertEquals(StashSource.NotFromStash, chosenSources().single())
    }

    @Test
    fun create_formClosedWhileSaving_stillCreatesTheEntry() = runTest {
        addBread(home, monday)
        val viewModel = addViewModel()
        viewModel.choose(StashSource.NotFromStash)
        eventStore.gate = CompletableDeferred()

        viewModel.create(bread, AbsoluteQuantity.Weight(200.grams), isTracked = true)
        viewModel.viewModelScope.cancel()
        eventStore.gate.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertIs<FoodDiaryEntryCreatedEntryEvent>(eventStore.stored.last())
    }

    @Test
    fun update_sourceAndAmountChanged_takesTheNewAmountBeforeTheEntryChanges() = runTest {
        addBread(work, monday)
        val id = logBread()
        val viewModel = updateViewModel(id)

        viewModel.choose(work)
        viewModel.update(AbsoluteQuantity.Weight(200.grams), isTracked = true)
        viewModel.updatedEvent.first()

        val (chosen, taken, changed) = eventStore.stored.takeLast(3)
        assertEquals(StashSourceChosenEvent(id, work, emptySet()), chosen)
        assertEquals(200.grams, (taken as BatchAmountTakenEvent).amount)
        assertEquals(FoodDiaryEntrySnapshotChangedEntryEvent(id, bread(200)), changed)
    }

    @Test
    fun update_dateMovedBeforeItsBatch_storesNotFromStash() = runTest {
        addBread(home, friday)
        addBread(work, monday)
        val id = logBread()
        stashService.takeFood(checkNotNull(diaryService.observe(id).first()))
        val viewModel = updateViewModel(id)

        viewModel.selectDate(LocalDate(2026, 1, 7))
        viewModel.update(AbsoluteQuantity.Weight(100.grams), isTracked = true)
        viewModel.updatedEvent.first()

        assertEquals(StashSource.NotFromStash, chosenSources().single())
    }

    @Test
    fun update_formClosedWhileSaving_stillChangesTheEntry() = runTest {
        addBread(work, monday)
        val id = logBread()
        val viewModel = updateViewModel(id)
        viewModel.choose(work)
        eventStore.gate = CompletableDeferred()

        viewModel.update(AbsoluteQuantity.Weight(200.grams), isTracked = true)
        viewModel.viewModelScope.cancel()
        eventStore.gate.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals(
            FoodDiaryEntrySnapshotChangedEntryEvent(id, bread(200)),
            eventStore.stored.last(),
        )
    }

    private fun chosenSources() =
        eventStore.stored.filterIsInstance<StashSourceChosenEvent>().map { it.source }

    private suspend fun addBread(stash: StashSource.FromStash, addedAt: Instant) {
        stashService.handle(StashListCommand.Create(home.stashId, "Home"))
        stashService.handle(StashListCommand.Create(work.stashId, "Work"))
        stashService.addFoods(listOf(bread(500)), stash.stashId, addedAt)
    }

    /** Logs 100 g on Friday. */
    private suspend fun logBread(): FoodDiaryEntryId {
        val id = FoodDiaryEntryId()
        diaryService.handle(
            id,
            FoodDiaryEntryCommand.Create(id, setOf(profile.id), bread(100), meal.id, friday),
        )
        return id
    }

    private suspend fun addViewModel(): AddFoodDiaryEntryViewModel {
        val viewModel =
            AddFoodDiaryEntryViewModel(
                initialMealId = meal.id,
                initialDate = null,
                foodDiaryService = diaryService,
                stashService = stashService,
                mealPlanService = mealPlanService,
                appProfileManager = AppProfileManager(accountService, ActiveProfile(profile)),
                accountService = accountService,
                savedStateHandle = SavedStateHandle(),
            )
        val _ = viewModel.uiState.first { it is AddFoodDiaryEntryUiState.Ready }
        return viewModel
    }

    private suspend fun updateViewModel(id: FoodDiaryEntryId): UpdateFoodDiaryEntryViewModel {
        val viewModel =
            UpdateFoodDiaryEntryViewModel(
                entryId = id,
                foodDiaryService = diaryService,
                stashService = stashService,
                mealPlanService = mealPlanService,
                accountService = accountService,
                savedStateHandle = SavedStateHandle(),
            )
        val _ = viewModel.uiState.first { it is UpdateFoodDiaryEntryUiState.Ready }
        return viewModel
    }

    private suspend fun AddFoodDiaryEntryViewModel.choose(source: StashSource) {
        chooseStashSource(source)
        val _ = uiState.first { (it as? AddFoodDiaryEntryUiState.Ready)?.chosenStashSource != null }
    }

    private suspend fun UpdateFoodDiaryEntryViewModel.choose(source: StashSource) {
        chooseStashSource(source)
        val _ = uiState.first {
            (it as? UpdateFoodDiaryEntryUiState.Ready)?.chosenStashSource != null
        }
    }

    private fun bread(grams: Int) =
        MeasuredFoodSnapshot(
            bread.toSnapshot(),
            FoodSnapshotQuantity.Weight(grams.grams, null, null),
        )
}

private object NoReferences : FoodDiaryEntryCompositionRepository, FoodDiaryEntryMealRepository {
    override suspend fun findEntriesUsing(id: FoodSnapshotId.Tracked) =
        emptyList<FoodDiaryEntryId>()

    override suspend fun saveReferences(
        id: FoodDiaryEntryId,
        trackedIds: Set<FoodSnapshotId.Tracked>,
    ) = Unit

    override suspend fun removeReferences(id: FoodDiaryEntryId) = Unit

    override suspend fun findEntriesUsing(mealId: MealId) = emptyList<FoodDiaryEntryId>()

    override suspend fun saveReference(diaryEntryId: FoodDiaryEntryId, mealId: MealId) = Unit

    override suspend fun removeReference(entryId: FoodDiaryEntryId) = Unit
}

private class ActiveProfile(profile: Profile) : DataStore<Preferences> {
    override val data =
        flowOf(preferencesOf(stringPreferencesKey("profileId") to profile.id.value.toString()))

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) =
        error("The profile does not change here")
}
