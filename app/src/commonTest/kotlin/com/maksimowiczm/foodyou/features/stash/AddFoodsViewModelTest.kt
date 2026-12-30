package com.maksimowiczm.foodyou.features.stash

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.SavedStateHandle
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutrientValue.Companion.toNutrientValue
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedCompositeFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.kilocalories
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.features.diary.NoReferences
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.BatchAddedEvent
import com.maksimowiczm.foodyou.stash.domain.EntryStashes
import com.maksimowiczm.foodyou.stash.domain.StashId
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.ChosenPlan
import io.github.psm8.kcalibi.assumedeating.ChosenPlanRememberedEvent
import io.github.psm8.kcalibi.assumedeating.EatingHabits
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import io.github.psm8.kcalibi.assumedeating.UsePlanSetEvent
import io.github.psm8.kcalibi.assumedeating.needsUsePeriod
import io.github.psm8.kcalibi.features.assumedeating.DishIngredients
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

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
    private val notifier = InMemoryEventNotifier()
    private val stashService = StashService(eventStore, notifier, FakeBatchRepository())
    private val assumedEatingService =
        AssumedEatingService(
            eventStore,
            notifier,
            stashService,
            MealPlanService(eventStore, notifier),
            AccountService(eventStore, notifier),
            FoodDiaryService(eventStore, notifier, NoReferences, NoReferences),
        )
    private val savedState = SavedStateHandle()

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun save_changedAndRemovedFoods_storesTheFoodsAsShown() = runTest {
        val viewModel = viewModel()
        listOf(milk, bread, cheese).forEach { viewModel.add(it, grams = 100) }

        viewModel.openAdded(1)
        viewModel.confirm(bread, grams = 250)
        viewModel.remove(0)
        viewModel.save(stashId)

        assertEquals(AddFoodsUiEvent.Saved, viewModel.uiEvents.first())
        assertEquals(listOf(measured(bread, 250), measured(cheese, 100)), eventStore.addedFoods())
        assertEquals(2, eventStore.stored.filterIsInstance<UsePlanSetEvent>().size)
    }

    @Test
    fun save_foodWhoseAmountWasChangedLater_keepsItsChosenPlan() = runTest {
        val week = ChosenPlan(UsePeriod.Days(7), emptySet())
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100, week)

        viewModel.openAdded(0)
        viewModel.confirm(milk, grams = 200)
        viewModel.save(stashId)

        assertEquals(
            listOf(ChosenPlanRememberedEvent(milk, week)),
            eventStore.stored.filterIsInstance<ChosenPlanRememberedEvent>(),
        )
    }

    @Test
    fun save_riceBoughtAgainUntouched_lasts3MonthsWithoutAsking() = runTest {
        val rice = FoodSnapshotId.OpenFoodFacts("4")
        val firstTime = viewModel()
        firstTime.add(rice, grams = 1000, ChosenPlan(UsePeriod.Months(3)))
        firstTime.save(stashId)

        val habits = assumedEatingService.observeHabits().first()
        val again = viewModel()
        again.open(rice)
        assertTrue(measured(rice, 5000).needsUsePeriod(ChosenPlan(), dailyGoal = null))
        assertFalse(measured(rice, 5000).needsUsePeriod(again.lastChoice(habits), dailyGoal = null))
        again.confirm(rice, grams = 5000, habits = habits)
        again.save(stashId)

        val plans = eventStore.stored.filterIsInstance<UsePlanSetEvent>()
        assertEquals(2, plans.size)
        assertEquals(
            plans.last().start.date.plus(3, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY),
            plans.last().lastDay,
        )
    }

    @Test
    fun save_earlierEntryRemoved_untouchedOneKeepsWhatItShowed() = runTest {
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100, ChosenPlan(UsePeriod.Days(7)))
        viewModel.add(milk, grams = 5000)

        viewModel.remove(0)
        viewModel.save(stashId)

        assertEquals(listOf<Int?>(7), eventStore.plannedDays())
        assertEquals(emptyList(), eventStore.remembered())
    }

    @Test
    fun save_earlierEntryChangedToOneMeal_untouchedOneKeepsWhatItShowed() = runTest {
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100, ChosenPlan(UsePeriod.Days(7)))
        viewModel.add(milk, grams = 5000)

        viewModel.openAdded(0)
        viewModel.confirm(milk, grams = 100, ChosenPlan(UsePeriod.OneMeal))
        viewModel.save(stashId)

        assertEquals(listOf(null, 7), eventStore.plannedDays())
        assertEquals(listOf(ChosenPlan(UsePeriod.OneMeal)), eventStore.remembered())
    }

    @Test
    fun save_earlierEntryChangedTo3Days_remembers3DaysAndNotTheUntouchedOne() = runTest {
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100, ChosenPlan(UsePeriod.OneMeal))
        viewModel.add(milk, grams = 5000)

        viewModel.openAdded(0)
        viewModel.confirm(milk, grams = 100, ChosenPlan(UsePeriod.Days(3)))
        viewModel.save(stashId)

        assertEquals(listOf(3, null), eventStore.plannedDays())
        assertEquals(listOf(ChosenPlan(UsePeriod.Days(3))), eventStore.remembered())
    }

    @Test
    fun lastChoice_thirdPurchaseInOneList_isStillTheFirstOne() = runTest {
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100, ChosenPlan(UsePeriod.Months(3)))
        viewModel.add(milk, grams = 100)
        viewModel.open(milk)

        assertEquals(ChosenPlan(UsePeriod.Months(3)), viewModel.lastChoice())
    }

    @Test
    fun lastChoice_openedAgain_isWhatItShowedWithThePeriodStillOpen() = runTest {
        val onlyMeals = ChosenPlan(suitedMeals = setOf(MealId()))
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100, habits = EatingHabits(mapOf(milk to onlyMeals)))
        viewModel.add(milk, grams = 100, ChosenPlan(UsePeriod.Days(3)))
        viewModel.openAdded(0)

        assertEquals(onlyMeals, viewModel.lastChoice())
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
    fun save_listRestoredAsItWasBeforeSaving_addsOnlyWhatIsNew() = runTest {
        val viewModel = viewModel()
        viewModel.add(milk, grams = 100)
        val beforeSaving = savedState.keys().associateWith { savedState.get<Any>(it) }
        viewModel.save(stashId)

        val restored = viewModel(SavedStateHandle(beforeSaving))
        restored.add(bread, grams = 200)
        restored.save(stashId)

        assertEquals(listOf(measured(milk, 100), measured(bread, 200)), eventStore.addedFoods())
    }

    @Test
    fun save_listStoredBeforeFoodsHadBatchIds_addsItOnce() = runTest {
        viewModel().add(milk, grams = 100)
        val stored = Json.parseToJsonElement(savedState.get<String>("foods_to_add")!!).jsonArray
        val old = JsonArray(stored.map { JsonObject(it.jsonObject - "batchId") }).toString()
        assertNotEquals(stored.toString(), old)

        val restoredState = SavedStateHandle(mapOf("foods_to_add" to old))
        val restored = viewModel(restoredState)
        val beforeSaving = restoredState.keys().associateWith { restoredState.get<Any>(it) }
        restored.save(stashId)
        viewModel(SavedStateHandle(beforeSaving)).save(stashId)

        assertEquals(listOf(measured(milk, 100)), eventStore.addedFoods())
    }

    @Test
    fun save_dishThatTakesItsIngredients_lowersTheStash() = runTest {
        assumedEatingService.addFoods(
            listOf(Purchase(measured(milk, 1000), lastChoice = ChosenPlan())),
            stashId = null,
            Clock.System.now(),
        )
        val viewModel = viewModel()

        viewModel.open(bread)
        viewModel.confirm(dish(milkGrams = 300, takesIngredients = true))
        viewModel.open(bread)
        viewModel.confirm(dish(milkGrams = 200, takesIngredients = false))
        viewModel.save(null)

        val left = stashService.observeBatches().first().map { it.amountLeft }
        assertEquals(measured(milk, 700).quantity, left.first())
        assertEquals(3, left.size)
    }

    @Test
    fun cookedBefore_isWhatTheEarlierDishesInTheListTake() = runTest {
        val viewModel = viewModel()
        val dishes = listOf(true, false, true).map { dish(milkGrams = 300, it) }
        dishes.forEach {
            viewModel.open(bread)
            viewModel.confirm(it)
        }

        viewModel.openAdded(2)
        assertEquals(listOf(dishes[0].food), viewModel.cookedBefore(viewModel.openFood.value!!))

        viewModel.open(bread)
        assertEquals(
            listOf(dishes[0].food, dishes[2].food),
            viewModel.cookedBefore(viewModel.openFood.value!!),
        )
    }

    @Test
    fun remove_dishThatTookAllMilk_leavesItToTheNextDish() = runTest {
        assumedEatingService.addFoods(
            listOf(Purchase(measured(milk, 500), lastChoice = ChosenPlan())),
            stashId = null,
            Clock.System.now(),
        )
        val viewModel = viewModel()
        // As in the dialog, when the user changes nothing.
        suspend fun add(dish: Purchase) {
            viewModel.open(bread)
            val stashes =
                EntryStashes(
                    stashService.observeStashes().first(),
                    stashService.observeBatches().first(),
                    released = emptySet(),
                )
            val cookedBefore = viewModel.cookedBefore(viewModel.openFood.value!!)
            val ingredients = DishIngredients(stashes, cookedBefore, mutableStateOf(null))
            viewModel.confirm(dish.copy(takesIngredients = ingredients.areTakenFor(dish.food)))
        }
        add(dish(milkGrams = 500, takesIngredients = false))
        add(dish(milkGrams = 300, takesIngredients = false))

        viewModel.remove(0)
        viewModel.save(null)

        assertEquals(
            listOf(measured(milk, 200).quantity, measured(milk, 300).quantity),
            stashService.observeBatches().first().map { it.amountLeft },
        )
    }

    private fun dish(milkGrams: Int, takesIngredients: Boolean) =
        Purchase(
            MeasuredFoodSnapshot(
                TrackedCompositeFoodSnapshot(
                    id = FoodSnapshotId.UserRecipe(Uuid.random()),
                    name = FoodName(fallback = "Dish"),
                    brand = null,
                    image = null,
                    components = listOf(measured(milk, milkGrams)),
                ),
                measured(milk, milkGrams).quantity,
            ),
            lastChoice = ChosenPlan(),
            takesIngredients = takesIngredients,
        )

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

    private fun viewModel(savedStateHandle: SavedStateHandle = savedState) =
        AddFoodsViewModel(
            stashService = stashService,
            assumedEatingService = assumedEatingService,
            loadFood = { id ->
                loading.await()
                failure ?: RemoteData.Success(FoodToAdd(measured(id, 1), isLiquid = false))
            },
            findUserProduct = { barcode -> ownProduct.takeIf { barcode == ownBarcode } },
            savedStateHandle = savedStateHandle,
        )

    private fun AddFoodsViewModel.add(
        id: FoodSnapshotId.Tracked,
        grams: Int,
        chosenPlan: ChosenPlan = ChosenPlan(),
        habits: EatingHabits = EatingHabits(),
    ) {
        open(id)
        confirm(id, grams, chosenPlan, habits)
    }

    /** Confirms the open food as the dialog does. */
    private fun AddFoodsViewModel.confirm(
        id: FoodSnapshotId.Tracked,
        grams: Int,
        chosenPlan: ChosenPlan = ChosenPlan(),
        habits: EatingHabits = EatingHabits(),
    ) = confirm(Purchase(measured(id, grams), chosenPlan, lastChoice(habits)))

    private fun measured(id: FoodSnapshotId.Tracked, grams: Int) =
        MeasuredFoodSnapshot(
            snapshot =
                TrackedLeafFoodSnapshot(
                    id = id,
                    name = FoodName(fallback = "Food"),
                    brand = null,
                    image = null,
                    nutritionFacts = NutritionFacts(energy = 100.kilocalories.toNutrientValue()),
                ),
            quantity = FoodSnapshotQuantity.Weight(grams.grams, null, null),
        )
}

/** How many days each use plan covers, null for one meal. */
private fun FakeEventStore.plannedDays() =
    stored.filterIsInstance<UsePlanSetEvent>().map { plan ->
        plan.lastDay?.let { plan.start.date.daysUntil(it) + 1 }
    }

private fun FakeEventStore.remembered() =
    stored.filterIsInstance<ChosenPlanRememberedEvent>().map { it.choice }

private fun FakeEventStore.addedFoods() =
    stored.filterIsInstance<BatchAddedEvent>().map {
        it.snapshot
    }
