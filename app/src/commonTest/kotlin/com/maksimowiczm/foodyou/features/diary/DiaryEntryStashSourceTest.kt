package com.maksimowiczm.foodyou.features.diary

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.SavedStateHandle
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
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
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
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchAmountTakenEvent
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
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
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

/** The stash decides from the source, so it has to be stored before the diary entry. */
class DiaryEntryStashSourceTest {
    private val profile =
        Profile(
            name = "Me",
            avatar = Profile.Avatar.Predefined(Profile.Avatar.Predefined.Variant.Man),
        )
    private val meal = Meal(name = "Lunch", timeWindow = Meal.TimeWindow.AllDay)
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
        RecordingEventStore(
            "Account" to ProfileAddedEvent(profile),
            "MealPlan" to MealAddedEvent(meal),
        )
    private val notifier = InMemoryEventNotifier()
    private val stashService = StashService(eventStore, notifier, InMemoryBatches())
    private val diaryService = FoodDiaryService(eventStore, notifier, NoReferences, NoReferences)
    private val accountService = AccountService(eventStore, notifier)
    private val mealPlanService = MealPlanService(eventStore, notifier)

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun create_sourceChosen_storesItBeforeTheEntry() = runTest {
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

        viewModel.chooseStashSource(StashSource.NotFromStash)
        val _ =
            viewModel.uiState.first {
                (it as? AddFoodDiaryEntryUiState.Ready)?.chosenStashSource != null
            }
        viewModel.create(bread, AbsoluteQuantity.Weight(200.grams), isTracked = true)
        val id = viewModel.createdUiEvent.first().entryId

        val (chosen, created) = eventStore.stored.takeLast(2)
        assertEquals(StashSourceChosenEvent(id, StashSource.NotFromStash, emptySet()), chosen)
        assertEquals(id, (created as FoodDiaryEntryCreatedEntryEvent).diaryEntryId)
    }

    @Test
    fun update_sourceAndAmountChanged_takesTheNewAmountBeforeTheEntryChanges() = runTest {
        stashService.handle(StashListCommand.Create(work.stashId, "Work"))
        stashService.addFoods(listOf(bread(500)), work.stashId, addedAt = Clock.System.now())
        val id = FoodDiaryEntryId()
        diaryService.handle(
            id,
            FoodDiaryEntryCommand.Create(
                id = id,
                profileIds = setOf(profile.id),
                snapshot = bread(100),
                mealId = meal.id,
                entryTimestamp = Clock.System.now(),
            ),
        )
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

        viewModel.chooseStashSource(work)
        val _ =
            viewModel.uiState.first {
                (it as? UpdateFoodDiaryEntryUiState.Ready)?.chosenStashSource != null
            }
        viewModel.update(AbsoluteQuantity.Weight(200.grams), isTracked = true)
        viewModel.updatedEvent.first()

        val (chosen, taken, changed) = eventStore.stored.takeLast(3)
        assertEquals(StashSourceChosenEvent(id, work, emptySet()), chosen)
        assertEquals(200.grams, (taken as BatchAmountTakenEvent).amount)
        assertEquals(FoodDiaryEntrySnapshotChangedEntryEvent(id, bread(200)), changed)
    }

    private fun bread(grams: Int) =
        MeasuredFoodSnapshot(
            bread.toSnapshot(),
            FoodSnapshotQuantity.Weight(grams.grams, null, null),
        )
}

private class RecordingEventStore(vararg initial: Pair<String, DomainEvent>) : EventStore {
    private val events = MutableStateFlow(initial.toList())

    val stored
        get() = events.value.map { it.second }

    override suspend fun load(stream: String): Iterable<DomainEvent> = events.value.of(stream)

    override fun observe(stream: String): Flow<Iterable<DomainEvent>> = events.map {
        it.of(stream)
    }

    override suspend fun publishAll(eventsByStream: Map<String, List<DomainEvent>>) =
        events.update {
            it + eventsByStream.flatMap { (stream, new) -> new.map { stream to it } }
        }

    private fun List<Pair<String, DomainEvent>>.of(stream: String) = filter {
        it.first == stream
    }
        .map { it.second }
}

private class InMemoryBatches : BatchRepository {
    private val batches = MutableStateFlow(emptyMap<BatchId, Batch>())

    override fun observeOpen(): Flow<List<Batch>> = batches.map { it.values.toList() }

    override suspend fun findUsedBy(diaryEntryId: FoodDiaryEntryId): List<Batch> =
        batches.value.values.filter { diaryEntryId in it.taken }

    override suspend fun save(batch: Batch) = batches.update { it + (batch.id to batch) }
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
