package com.maksimowiczm.foodyou.features.stash

import androidx.lifecycle.SavedStateHandle
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.BatchAddedEvent
import com.maksimowiczm.foodyou.stash.domain.StashId
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.EatingHabits
import io.github.psm8.kcalibi.assumedeating.UseChoice
import io.github.psm8.kcalibi.assumedeating.UseChoiceRememberedEvent
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import io.github.psm8.kcalibi.assumedeating.UsePlanSetEvent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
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
        viewModel.confirm(measured(bread, 250), useChoice = UseChoice())
        viewModel.remove(0)
        viewModel.save(stashId)

        assertEquals(AddFoodsUiEvent.Saved, viewModel.uiEvents.first())
        assertEquals(listOf(measured(bread, 250), measured(cheese, 100)), eventStore.addedFoods())
        assertEquals(2, eventStore.stored.filterIsInstance<UsePlanSetEvent>().size)
    }

    @Test
    fun save_foodWhoseAmountWasChangedLater_keepsItsUseChoice() = runTest {
        val week = UseChoice(UsePeriod.Days(7), emptySet())
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100, week)

        viewModel.openAdded(0)
        viewModel.confirm(measured(milk, 200), useChoice = UseChoice())
        viewModel.save(stashId)

        assertEquals(
            listOf(UseChoiceRememberedEvent(milk, week)),
            eventStore.stored.filterIsInstance<UseChoiceRememberedEvent>(),
        )
    }

    @Test
    fun lastChoice_thirdPurchaseInOneList_isStillTheFirstOne() = runTest {
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100, UseChoice(UsePeriod.Months(3)))
        viewModel.add(milk, grams = 100)
        viewModel.open(milk)

        assertEquals(UseChoice(UsePeriod.Months(3)), viewModel.lastChoice())
    }

    @Test
    fun lastChoice_openedAgain_ignoresLaterFoodsAndAddsItsOwn() = runTest {
        val remembered =
            EatingHabits(useChoices = mapOf(milk to UseChoice(UsePeriod.Days(3), emptySet())))
        val meals = setOf(MealId())
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100, UseChoice(suitedMeals = meals))
        viewModel.add(milk, grams = 100, UseChoice(UsePeriod.OneMeal))
        viewModel.openAdded(0)

        assertEquals(UseChoice(UsePeriod.Days(3), meals), viewModel.lastChoice(remembered))
    }

    private fun AddFoodsViewModel.lastChoice(habits: EatingHabits = EatingHabits()) =
        lastChoice(checkNotNull(openFood.value), habits)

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
        val viewModel = viewModel()
        failure = RemoteData.NotFound

        viewModel.open(bread)

        assertEquals(AddFoodsUiEvent.Unavailable, viewModel.uiEvents.first())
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

        assertEquals(AddFoodsUiEvent.Unavailable, viewModel.uiEvents.first())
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

    private fun viewModel(): AddFoodsViewModel {
        val notifier = InMemoryEventNotifier()
        val stashService = StashService(eventStore, notifier, FakeBatchRepository())
        return AddFoodsViewModel(
            stashService = stashService,
            assumedEatingService =
                AssumedEatingService(
                    eventStore,
                    notifier,
                    stashService,
                    MealPlanService(eventStore, notifier),
                    AccountService(eventStore, notifier),
                ),
            loadFood = { id ->
                loading.await()
                failure ?: RemoteData.Success(FoodToAdd(measured(id, 1), isLiquid = false))
            },
            findUserProduct = { barcode -> ownProduct.takeIf { barcode == ownBarcode } },
            savedStateHandle = savedState,
        )
    }

    private fun AddFoodsViewModel.add(
        id: FoodSnapshotId.Tracked,
        grams: Int,
        useChoice: UseChoice = UseChoice(),
    ) {
        open(id)
        confirm(measured(id, grams), useChoice)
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

private fun FakeEventStore.addedFoods() =
    stored.filterIsInstance<BatchAddedEvent>().map {
        it.snapshot
    }
