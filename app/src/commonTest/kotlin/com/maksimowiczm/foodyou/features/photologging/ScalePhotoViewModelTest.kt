package com.maksimowiczm.foodyou.features.photologging

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.common.event.subscribe
import com.maksimowiczm.foodyou.features.diary.ActiveProfile
import com.maksimowiczm.foodyou.features.diary.NoReferences
import com.maksimowiczm.foodyou.features.stash.FakeBatchRepository
import com.maksimowiczm.foodyou.features.stash.FakeEventStore
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralApiError
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCreatedEntryEvent
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealAddedEvent
import com.maksimowiczm.foodyou.photologging.application.ScalePhotoReader
import com.maksimowiczm.foodyou.photologging.domain.ListedFood
import com.maksimowiczm.foodyou.photologging.domain.LooseFoodMatch
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.RecognisedFood
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import com.maksimowiczm.foodyou.stash.application.StashFoodDiarySynchronizer
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.StashSource
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class ScalePhotoViewModelTest {
    private val monday = LocalDateTime(2026, 1, 5, 18, 0)
    private val thursdayAt13 = LocalDateTime(2026, 1, 8, 13, 0)
    private val fridayAt13 = LocalDateTime(2026, 1, 9, 13, 0)
    private val profile =
        Profile(
            name = "Me",
            avatar = Profile.Avatar.Predefined(Profile.Avatar.Predefined.Variant.Man),
        )
    private val breakfast = meal("Breakfast", from = 7, until = 9)
    private val lunch = meal("Lunch", from = 12, until = 14)

    private val ham = food(FoodSnapshotId.OpenFoodFacts("1"), "Ham")
    private val milk = food(FoodSnapshotId.OpenFoodFacts("2"), "Milk", isLiquid = true)
    private val stew = food(FoodSnapshotId.UserRecipe(Uuid.random()), "Stew")
    private val ownProduct = food(FoodSnapshotId.UserProduct(Uuid.random()), "Own product")

    private val rawTomato = food(FoodSnapshotId.SwissFoodComposition(1), "Tomato, raw")
    private val driedTomato = food(FoodSnapshotId.SwissFoodComposition(2), "Tomato, dried")

    /** What looking up each loose food finds, held back until [lookUpGate] opens. */
    private val looseFoodMatches =
        mapOf(
            "tomato" to listOf(rawTomato, driedTomato).map { it.toMatch() },
            "cherry tomato" to listOf(rawTomato).map { it.toMatch() },
        )
    private var looseFoodSearchError: Exception? = null
    private val lookUpGate = CompletableDeferred<Unit>()

    /** What loading a food gives, held back until [loadGate] opens. */
    private val loadable = mutableMapOf<FoodSnapshotId, FoodToAdd>()
    private var loadGate = CompletableDeferred(Unit)

    private val server = FakePhotoServer(recognised(ham, 30.0))
    private val eventStore =
        FakeEventStore("MealPlan" to MealAddedEvent(breakfast), "MealPlan" to MealAddedEvent(lunch))
    private val notifier = InMemoryEventNotifier()
    private val stashService = StashService(eventStore, notifier, FakeBatchRepository())
    private val diaryService = FoodDiaryService(eventStore, notifier, NoReferences, NoReferences)

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun save_knownHamAt30g_logsItForLunchAndLeaves70g() = runTest {
        val viewModel = takePhoto()

        assertEquals(
            listOf(ListedFood(ham.id, "Ham"), ListedFood(milk.id, "Milk")),
            server.listed.single(),
        )
        assertEquals(ham, viewModel.state().food)
        assertEquals(30.0, viewModel.state().amount)
        assertEquals(lunch, viewModel.state().selectedMeal)
        assertEquals(emptyList(), loggedEntries())
        assertEquals(100.0, hamLeft())

        viewModel.save(isTracked = true)

        assertEquals(ScalePhotoUiEvent.Saved, viewModel.uiEvents.first())
        val entry = loggedEntries().single()
        assertEquals(ham.snapshot.snapshot, entry.snapshot.snapshot)
        assertEquals(grams(30.0), entry.snapshot.quantity)
        assertEquals(lunch.id, entry.mealId)
        assertEquals(setOf(profile.id), entry.profileIds)
        assertEquals(70.0, hamLeft())
    }

    @Test
    fun save_everythingChanged_logsWhatTheUserChose() = runTest {
        val viewModel = takePhoto()

        viewModel.pickFood(stew.id)
        viewModel.changeAmount(45.0)
        viewModel.selectMeal(breakfast.id)
        viewModel.selectDateTime(thursdayAt13)
        viewModel.save(isTracked = true)

        val entry = loggedEntries().single()
        assertEquals(stew.snapshot.snapshot, entry.snapshot.snapshot)
        assertEquals(grams(45.0), entry.snapshot.quantity)
        assertEquals(breakfast.id, entry.mealId)
        assertEquals(thursdayAt13.instant(), entry.entryTimestamp)
    }

    @Test
    fun save_notFromStashChosen_leavesTheStashAlone() = runTest {
        val viewModel = takePhoto()

        viewModel.chooseStashSource(StashSource.NotFromStash)
        viewModel.save(isTracked = true)

        assertEquals(1, loggedEntries().size)
        assertEquals(100.0, hamLeft())
    }

    @Test
    fun pickFood_stashSourceChosenForHam_isForgottenForStew() = runTest {
        val viewModel = takePhoto()
        viewModel.chooseStashSource(StashSource.NotFromStash)

        viewModel.pickFood(stew.id)

        assertNull(viewModel.state().chosenStashSource)
    }

    @Test
    fun readPhoto_againFindsHamInsteadOfStew_forgetsTheStashSourceOfStew() = runTest {
        server.answer = Err(PhotoServerError.NoConnection)
        val viewModel = takePhoto()
        viewModel.pickFood(stew.id)
        viewModel.chooseStashSource(StashSource.NotFromStash)

        server.answer = recognised(ham, 30.0)
        viewModel.readPhoto()

        assertEquals(ham, viewModel.state().food)
        assertEquals(30.0, viewModel.state().amount)
        assertNull(viewModel.state().chosenStashSource)
    }

    @Test
    fun save_pickedStewStillLoading_logsNothingUntilItIsLoaded() = runTest {
        val viewModel = takePhoto()
        loadGate = CompletableDeferred()
        viewModel.pickFood(stew.id)

        assertTrue(viewModel.state().isLoadingFood)
        viewModel.save(isTracked = true)
        assertEquals(emptyList(), loggedEntries())

        loadGate.complete(Unit)
        assertFalse(viewModel.state().isLoadingFood)
        viewModel.save(isTracked = true)
        assertEquals(stew.snapshot.snapshot, loggedEntries().single().snapshot.snapshot)
    }

    @Test
    fun openPhoto_anotherFoodCanFitToo_isPointedOutUntilTheUserPicksOne() = runTest {
        server.answer = recognised(ham, 30.0, isUnsure = true)
        val viewModel = takePhoto()

        assertEquals(ham, viewModel.state().food)
        assertTrue(viewModel.state().isFoodUnsure)

        viewModel.pickFood(ham.id)

        assertFalse(viewModel.state().isFoodUnsure)
    }

    @Test
    fun pickFood_hamChangedSinceThePhoto_showsTheChangedHam() = runTest {
        val viewModel = takePhoto()
        val changed = food(ham.id, "Smoked ham")
        loadable[ham.id] = changed

        viewModel.pickFood(ham.id)

        assertEquals(changed, viewModel.state().food)
    }

    @Test
    fun readPhoto_againButUnreadable_keepsWhatTheUserFilledIn() = runTest {
        server.answer = Err(PhotoServerError.NoConnection)
        val viewModel = takePhoto()
        viewModel.pickFood(stew.id)
        viewModel.changeAmount(200.0)

        server.answer = Ok(Recognition(RecognisedFood.UnknownMeal, null))
        viewModel.readPhoto()

        assertEquals(stew, viewModel.state().food)
        assertEquals(200.0, viewModel.state().amount)
    }

    @Test
    fun save_tappedTwice_logsTheFoodOnce() = runTest {
        val viewModel = takePhoto()
        eventStore.gate = CompletableDeferred()

        viewModel.save(isTracked = true)
        viewModel.save(isTracked = true)
        eventStore.gate.complete(Unit)

        assertEquals(1, loggedEntries().size)
    }

    @Test
    fun openPhoto_unreadableWeight_isMarkedUntilTheUserEntersIt() = runTest {
        server.answer = recognised(ham, grams = null)
        val viewModel = takePhoto()

        assertEquals(ham, viewModel.state().food)
        assertNull(viewModel.state().amount)
        assertTrue(viewModel.state().isWeightUnread)
        assertNull(viewModel.state().measuredFood)

        viewModel.changeAmount(30.0)

        assertFalse(viewModel.state().isWeightUnread)
        assertEquals(grams(30.0), viewModel.state().measuredFood?.quantity)
    }

    @Test
    fun openPhoto_unknownMealAt350g_keepsTheWeightForThePickedRecipe() = runTest {
        server.answer = Ok(Recognition(RecognisedFood.UnknownMeal, 350.grams))
        val viewModel = takePhoto()

        assertNull(viewModel.state().food)
        assertEquals(350.0, viewModel.state().amount)

        viewModel.pickFood(stew.id)

        assertEquals(stew.snapshot.snapshot, viewModel.state().measuredFood?.snapshot)
        assertEquals(grams(350.0), viewModel.state().measuredFood?.quantity)
    }

    @Test
    fun openPhoto_milkAt200g_isFilledInAs200Millilitres() = runTest {
        server.answer = recognised(milk, 200.0)

        assertEquals(
            FoodSnapshotQuantity.Volume(200.milliliters, null, null),
            takePhoto().state().measuredFood?.quantity,
        )
    }

    @Test
    fun openPhoto_offline_canBeFilledInByHand() = runTest {
        server.answer = Err(PhotoServerError.NoConnection)
        val viewModel = takePhoto()
        assertEquals(PhotoReading.Failed(PhotoServerError.NoConnection), viewModel.state().reading)

        viewModel.pickFood(stew.id)
        viewModel.changeAmount(200.0)
        viewModel.save(isTracked = true)

        assertEquals(grams(200.0), loggedEntries().single().snapshot.quantity)
    }

    @Test
    fun pickScanned_barcodeOfOwnProduct_picksIt() = runTest {
        server.answer = Ok(Recognition(RecognisedFood.UnknownPackage, 80.grams))
        val viewModel = takePhoto()

        viewModel.pickScanned("9")

        assertEquals(ownProduct, viewModel.state().food)
        assertEquals(80.0, viewModel.state().amount)
    }

    @Test
    fun pickScanned_textThatIsNoBarcode_isReportedAndKeepsTheFood() = runTest {
        val viewModel = takePhoto()

        viewModel.pickScanned("https://example.com")

        assertEquals(ScalePhotoUiEvent.FoodUnavailable, viewModel.uiEvents.first())
        assertEquals(ham, viewModel.state().food)
    }

    @Test
    fun openPhoto_looseTomatoAt120g_selectsTheBestMatchAndOffersTheOther() = runTest {
        lookUpGate.complete(Unit)
        server.answer = Ok(Recognition(RecognisedFood.Loose("tomato"), 120.grams))
        val viewModel = takePhoto()

        assertEquals(rawTomato, viewModel.state().food)
        assertEquals(grams(120.0), viewModel.state().foodToSave?.quantity)
        assertFalse(viewModel.state().isFoodUnsure)
        assertEquals(listOf(driedTomato.id), viewModel.state().otherMatches.map { it.id })

        viewModel.pickFood(driedTomato.id)

        assertEquals(driedTomato, viewModel.state().food)
        assertEquals(grams(120.0), viewModel.state().foodToSave?.quantity)
        assertEquals(listOf(rawTomato.id), viewModel.state().otherMatches.map { it.id })
    }

    @Test
    fun openPhoto_onlyAPlainTomatoForACherryTomato_isPointedOutUntilTheUserPicksOne() = runTest {
        lookUpGate.complete(Unit)
        server.answer = Ok(Recognition(RecognisedFood.Loose("cherry tomato"), 12.grams))
        val viewModel = takePhoto()

        assertEquals(rawTomato, viewModel.state().food)
        assertTrue(viewModel.state().isFoodUnsure)

        viewModel.pickFood(rawTomato.id)

        assertFalse(viewModel.state().isFoodUnsure)
    }

    @Test
    fun save_tomatoStillLookedUpAfterStewWasPicked_doesNotLogTheStew() = runTest {
        server.answer = Err(PhotoServerError.NoConnection)
        val viewModel = takePhoto()
        viewModel.pickFood(stew.id)
        server.answer = Ok(Recognition(RecognisedFood.Loose("tomato"), 120.grams))
        viewModel.readPhoto()

        assertTrue(viewModel.state().isLoadingFood)
        viewModel.save(isTracked = true)
        assertEquals(emptyList(), loggedEntries())

        lookUpGate.complete(Unit)
        assertEquals(rawTomato, viewModel.state().food)
        viewModel.save(isTracked = true)
        assertEquals(rawTomato.snapshot.snapshot, loggedEntries().single().snapshot.snapshot)
    }

    @Test
    fun openPhoto_looseFoodInNoDatabase_saysSoAndKeepsTheWeightForThePickedFood() = runTest {
        lookUpGate.complete(Unit)
        server.answer = Ok(Recognition(RecognisedFood.Loose("durian"), 120.grams))
        val viewModel = takePhoto()

        assertEquals(ScalePhotoUiEvent.FoodNotFound, viewModel.uiEvents.first())
        assertNull(viewModel.state().food)
        assertEquals(120.0, viewModel.state().amount)

        viewModel.pickFood(stew.id)

        assertEquals(grams(120.0), viewModel.state().foodToSave?.quantity)
    }

    @Test
    fun openPhoto_searchForLooseFoodFails_saysThatItFailedAndKeepsTheWeight() = runTest {
        lookUpGate.complete(Unit)
        looseFoodSearchError = FoodDataCentralApiError.RateLimitExceeded()
        server.answer = Ok(Recognition(RecognisedFood.Loose("durian"), 120.grams))
        val viewModel = takePhoto()

        assertEquals(
            ScalePhotoUiEvent.FoodSearchFailed(looseFoodSearchError!!),
            viewModel.uiEvents.first(),
        )
        assertEquals(120.0, viewModel.state().amount)
        assertFalse(viewModel.state().isLoadingFood)
    }

    /** A photo taken on Friday at 13:00 with 100 g of ham in the stash since Monday. */
    private suspend fun TestScope.takePhoto(): ScalePhotoViewModel {
        val _ =
            notifier.subscribe(
                backgroundScope,
                StashFoodDiarySynchronizer(stashService, diaryService),
            )
        testScheduler.runCurrent()
        stashService.addFoods(listOf(ham.snapshot), stashId = null, addedAt = monday.instant())

        listOf(ham, milk, stew, ownProduct, rawTomato, driedTomato).forEach {
            loadable[it.id] = it
        }
        val viewModel =
            ScalePhotoViewModel(
                photoReader =
                    ScalePhotoReader(
                        server,
                        FakeCredentialsRepository(credentials()),
                        ReversingCrypto,
                        Logger,
                    ),
                loadListedFoods = { listOf(ham, milk) },
                loadFood = {
                    loadGate.await()
                    RemoteData.Success(loadable.getValue(it))
                },
                findUserProduct = { barcode ->
                    (ownProduct.snapshot.id as FoodSnapshotId.UserProduct).takeIf {
                        barcode == "9"
                    }
                },
                findLooseFood = {
                    lookUpGate.await()
                    looseFoodSearchError?.let { error -> Err(error) }
                        ?: Ok(looseFoodMatches[it].orEmpty())
                },
                foodDiaryService = diaryService,
                stashService = stashService,
                mealPlanService = MealPlanService(eventStore, notifier),
                appProfileManager =
                    AppProfileManager(AccountService(eventStore, notifier), ActiveProfile(profile)),
                now = { fridayAt13 },
            )
        // Keeps the state up to date as the screen does.
        backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.openPhoto(byteArrayOf(1, 2, 3))
        testScheduler.runCurrent()
        return viewModel
    }

    context(scope: TestScope)
    private fun ScalePhotoViewModel.state(): ScalePhotoUiState {
        scope.testScheduler.runCurrent()
        return checkNotNull(uiState.value)
    }

    private fun TestScope.loggedEntries(): List<FoodDiaryEntryCreatedEntryEvent> {
        testScheduler.runCurrent()
        return eventStore.stored.filterIsInstance<FoodDiaryEntryCreatedEntryEvent>()
    }

    private suspend fun TestScope.hamLeft(): Double {
        testScheduler.runCurrent()
        val batch = stashService.observeBatches().first().single()
        return batch.amountLeft.absoluteQuantity.forceWeight().grams
    }

    private fun FoodToAdd.toMatch() = LooseFoodMatch(id, snapshot.snapshot.name)

    private val FoodToAdd.id: FoodSnapshotId.Tracked
        get() = snapshot.id as FoodSnapshotId.Tracked

    private fun recognised(food: FoodToAdd, grams: Double?, isUnsure: Boolean = false) =
        Ok(
            Recognition(
                RecognisedFood.Listed(food.id, isUnsure),
                grams?.grams,
            )
        )

    private fun meal(name: String, from: Int, until: Int) =
        Meal(
            name = name,
            timeWindow = Meal.TimeWindow.Range(LocalTime(from, 0), LocalTime(until, 0)),
        )

    private fun LocalDateTime.instant() = toInstant(TimeZone.currentSystemDefault())

    private fun grams(amount: Double) = FoodSnapshotQuantity.Weight(amount.grams, null, null)

    private fun food(id: FoodSnapshotId.Tracked, name: String, isLiquid: Boolean = false) =
        FoodToAdd(
            MeasuredFoodSnapshot(
                TrackedLeafFoodSnapshot(
                    id = id,
                    name = FoodName(fallback = name),
                    brand = null,
                    image = null,
                    nutritionFacts = NutritionFacts(),
                ),
                grams(100.0),
            ),
            isLiquid,
        )
}
