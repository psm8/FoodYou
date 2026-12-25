package com.maksimowiczm.foodyou.features.stash

import androidx.lifecycle.SavedStateHandle
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchAddedEvent
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.StashId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

class AddFoodsViewModelTest {
    private val stashId = StashId()
    private val milk = FoodSnapshotId.OpenFoodFacts("1")
    private val bread = FoodSnapshotId.OpenFoodFacts("2")
    private val cheese = FoodSnapshotId.OpenFoodFacts("3")

    private val eventStore = FakeEventStore()
    private val savedState = SavedStateHandle()

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun save_changedAndRemovedFoods_storesTheListAsShown() = runTest {
        val viewModel = viewModel()
        listOf(milk, bread, cheese).forEach { viewModel.add(it, grams = 100) }

        viewModel.openListed(1)
        viewModel.confirm(measured(bread, 250))
        viewModel.remove(0)
        viewModel.save(stashId)

        assertEquals(AddFoodsUiEvent.Saved, viewModel.uiEvents.first())
        assertEquals(listOf(measured(bread, 250), measured(cheese, 100)), eventStore.addedFoods())
    }

    @Test
    fun save_tappedTwice_storesTheListOnce() = runTest {
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100)
        eventStore.gate = CompletableDeferred()

        viewModel.save(stashId)
        viewModel.save(stashId)
        eventStore.gate.complete(Unit)

        assertEquals(1, eventStore.addedFoods().size)
    }

    @Test
    fun foods_appRestored_areStillOnTheList() = runTest {
        viewModel().add(milk, grams = 100)

        assertEquals(listOf(measured(milk, 100)), viewModel().foods.value.map { it.snapshot })
    }

    @Test
    fun foods_appRestoredAfterSaving_areNotAddedAgain() = runTest {
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100)

        viewModel.save(stashId)

        assertEquals(emptyList(), viewModel().foods.value)
    }

    @Test
    fun open_foodThatCannotBeLoaded_isReported() = runTest {
        val recipe = FoodSnapshotId.UserRecipe(stashId.value)
        val viewModel = viewModel(loadFood = { null })

        viewModel.open(recipe)

        assertEquals(AddFoodsUiEvent.Unavailable(recipe), viewModel.uiEvents.first())
        assertNull(viewModel.openFood.value)
    }

    private fun viewModel(
        loadFood: suspend (FoodSnapshotId.Tracked) -> FoodToAdd? = {
            FoodToAdd(measured(it, 1), isLiquid = false)
        }
    ) =
        AddFoodsViewModel(
            StashService(eventStore, InMemoryEventNotifier(), NoBatches),
            loadFood,
            savedState,
        )

    private fun AddFoodsViewModel.add(id: FoodSnapshotId.Tracked, grams: Int) {
        open(id)
        confirm(measured(id, grams))
    }

    private fun measured(id: FoodSnapshotId.Tracked, grams: Int) =
        MeasuredFoodSnapshot(
            snapshot =
                TrackedLeafFoodSnapshot(
                    id = id,
                    name = FoodName(fallback = "Food"),
                    brand = null,
                    image = null,
                    nutritionFacts = NutritionFacts(),
                ),
            quantity = FoodSnapshotQuantity.Weight(grams.grams, null, null),
        )
}

private object NoBatches : BatchRepository {
    override fun observeAll(): Flow<List<Batch>> = emptyFlow()

    override suspend fun save(batch: Batch) = Unit
}

private class FakeEventStore : EventStore {
    private val stored = mutableListOf<DomainEvent>()

    /** Holds back writes until it is completed. */
    var gate = CompletableDeferred(Unit)

    fun addedFoods() = stored.filterIsInstance<BatchAddedEvent>().map { it.snapshot }

    override suspend fun load(stream: String): Iterable<DomainEvent> = emptyList()

    override fun observe(stream: String): Flow<Iterable<DomainEvent>> = emptyFlow()

    override suspend fun publish(stream: String, events: Iterable<DomainEvent>) =
        publishAll(mapOf(stream to events.toList()))

    override suspend fun publishAll(eventsByStream: Map<String, List<DomainEvent>>) {
        gate.await()
        stored += eventsByStream.values.flatten()
    }
}
