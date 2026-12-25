package com.maksimowiczm.foodyou.features.stash

import androidx.lifecycle.SavedStateHandle
import com.maksimowiczm.foodyou.common.RemoteData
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
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.application.BatchProjection
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchAddedEvent
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.StashId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid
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

    private val ownProduct = FoodSnapshotId.UserProduct(Uuid.random())

    /** Holds back foods loaded from then on until it is completed. */
    private var loading = CompletableDeferred(Unit)
    private var failure: RemoteData<FoodToAdd>? = null
    private var ownBarcode = "9"

    private val eventStore = FakeEventStore()
    private val savedState = SavedStateHandle()

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun save_changedAndRemovedFoods_storesTheFoodsAsShown() = runTest {
        val viewModel = viewModel()
        listOf(milk, bread, cheese).forEach { viewModel.add(it, grams = 100) }

        viewModel.openAdded(1)
        viewModel.confirm(measured(bread, 250))
        viewModel.remove(0)
        viewModel.save(stashId)

        assertEquals(AddFoodsUiEvent.Saved, viewModel.uiEvents.first())
        assertEquals(listOf(measured(bread, 250), measured(cheese, 100)), eventStore.addedFoods())
    }

    @Test
    fun save_tappedTwice_storesTheFoodsOnce() = runTest {
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100)
        eventStore.gate = CompletableDeferred()

        viewModel.save(stashId)
        viewModel.save(stashId)
        eventStore.gate.complete(Unit)

        assertEquals(1, eventStore.addedFoods().size)
    }

    @Test
    fun foods_appRestored_areKept() = runTest {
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
        val viewModel = viewModel()
        failure = RemoteData.NotFound

        viewModel.open(recipe)

        assertEquals(AddFoodsUiEvent.Unavailable(recipe), viewModel.uiEvents.first())
        assertNull(viewModel.openFood.value)
    }

    @Test
    fun openAdded_whileAFoodIsLoading_staysOpen() = runTest {
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100)
        loading = CompletableDeferred()

        viewModel.openScanned("2")
        viewModel.openAdded(0)
        loading.complete(Unit)

        assertEquals(milk, viewModel.openFood.value?.food?.snapshot?.id)
    }

    @Test
    fun openScanned_loadedAfterAProductWasCreated_keepsTheProductOpen() = runTest {
        val viewModel = viewModel()
        val slowScan = CompletableDeferred<Unit>()
        loading = slowScan
        viewModel.openScanned("2")

        loading = CompletableDeferred(Unit)
        viewModel.open(ownProduct)
        slowScan.complete(Unit)

        assertEquals(ownProduct, viewModel.openFood.value?.food?.snapshot?.id)
    }

    @Test
    fun close_whileAFoodIsLoading_keepsItClosed() = runTest {
        val viewModel = viewModel()
        loading = CompletableDeferred()

        viewModel.openScanned("2")
        viewModel.close()
        loading.complete(Unit)

        assertNull(viewModel.openFood.value)
    }

    @Test
    fun openScanned_anotherFoodIsOpen_keepsItOpen() = runTest {
        val viewModel = viewModel()
        viewModel.open(milk)

        viewModel.openScanned("2")

        assertEquals(milk, viewModel.openFood.value?.food?.snapshot?.id)
    }

    @Test
    fun openScanned_sameBarcodeAfterDismissing_opensAgain() = runTest {
        val viewModel = viewModel()
        viewModel.openScanned("2")
        viewModel.close()

        viewModel.openScanned("2")

        assertEquals(bread, viewModel.openFood.value?.food?.snapshot?.id)
    }

    @Test
    fun openScanned_loadFails_isReportedAndKeepsTheFoodsToAdd() = runTest {
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100)
        failure = RemoteData.Error(Exception("offline"), null)

        viewModel.openScanned("2")

        assertEquals(AddFoodsUiEvent.Unavailable(bread), viewModel.uiEvents.first())
        assertEquals(listOf(measured(milk, 100)), viewModel.foods.value.map { it.snapshot })
    }

    @Test
    fun openScanned_ownProductSavedInTheOtherBarcodeForm_opensOwnProduct() = runTest {
        ownBarcode = "012345678905"
        val viewModel = viewModel()

        viewModel.openScanned("0012345678905")

        assertEquals(ownProduct, viewModel.openFood.value?.food?.snapshot?.id)
    }

    @Test
    fun openScanned_barcodeOfOwnProduct_opensOwnProduct() = runTest {
        val viewModel = viewModel()

        viewModel.openScanned("9")

        assertEquals(ownProduct, viewModel.openFood.value?.food?.snapshot?.id)
    }

    @Test
    fun openFood_appRestored_isStillOpen() = runTest {
        viewModel().open(milk)

        assertEquals(milk, viewModel().openFood.value?.food?.snapshot?.id)
    }

    private fun viewModel() =
        AddFoodsViewModel(
            stashService =
                StashService(
                    eventStore,
                    InMemoryEventNotifier(),
                    NoBatches,
                    BatchProjection(NoBatches),
                ),
            loadFood = { id ->
                loading.await()
                failure ?: RemoteData.Success(FoodToAdd(measured(id, 1), isLiquid = false))
            },
            findUserProduct = { barcode -> ownProduct.takeIf { barcode == ownBarcode } },
            savedStateHandle = savedState,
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
    override fun observeOpen(): Flow<List<Batch>> = emptyFlow()

    override suspend fun find(id: BatchId): Batch? = null

    override suspend fun findUsedBy(diaryEntryId: FoodDiaryEntryId): List<Batch> = emptyList()

    override suspend fun save(batch: Batch) = Unit
}

private class FakeEventStore : EventStore {
    private val stored = mutableListOf<DomainEvent>()

    /** Holds back writes until it is completed. */
    var gate = CompletableDeferred(Unit)

    fun addedFoods() = stored.filterIsInstance<BatchAddedEvent>().map { it.snapshot }

    override suspend fun load(stream: String): Iterable<DomainEvent> = emptyList()

    override fun observe(stream: String): Flow<Iterable<DomainEvent>> = emptyFlow()

    override suspend fun publishAll(eventsByStream: Map<String, List<DomainEvent>>) {
        gate.await()
        stored += eventsByStream.values.flatten()
    }
}
