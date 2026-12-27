package com.maksimowiczm.foodyou.features.photologging

import androidx.lifecycle.SavedStateHandle
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.Result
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
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCreatedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealAddedEvent
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.photologging.application.PhotoUpdateService
import com.maksimowiczm.foodyou.photologging.application.ScalePhotoReader
import com.maksimowiczm.foodyou.photologging.domain.ListedFood
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdate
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
import kotlinx.io.IOException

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

    /** What loading a food gives, held back until [loadGate] opens. */
    private val loadable = mutableMapOf<FoodSnapshotId, FoodToAdd>()
    private var loadGate = CompletableDeferred(Unit)

    private val photoId = Uuid.random()
    private val updates = FakePhotoUpdateRepository()
    private val storage = FakeScalePhotoStorage()
    private val savedState = SavedStateHandle()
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
        assertEquals(ham, viewModel.photo().food)
        assertEquals(30.0, viewModel.photo().amount)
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

        viewModel.pickFood(viewModel.photo().id, stew.id)
        viewModel.changeAmount(viewModel.photo().id, 45.0)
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

        viewModel.chooseStashSource(viewModel.photo().id, StashSource.NotFromStash)
        viewModel.save(isTracked = true)

        assertEquals(1, loggedEntries().size)
        assertEquals(100.0, hamLeft())
    }

    @Test
    fun pickFood_stashSourceChosenForHam_isForgottenForStew() = runTest {
        val viewModel = takePhoto()
        viewModel.chooseStashSource(viewModel.photo().id, StashSource.NotFromStash)

        viewModel.pickFood(viewModel.photo().id, stew.id)

        assertNull(viewModel.photo().chosenStashSource)
    }

    @Test
    fun readPhoto_againFindsHamInsteadOfStew_forgetsTheStashSourceOfStew() = runTest {
        server.answer = Err(PhotoServerError.NoConnection)
        val viewModel = takePhoto()
        viewModel.pickFood(viewModel.photo().id, stew.id)
        viewModel.chooseStashSource(viewModel.photo().id, StashSource.NotFromStash)

        server.answer = recognised(ham, 30.0)
        viewModel.readPhoto(viewModel.photo().id)

        assertEquals(ham, viewModel.photo().food)
        assertEquals(30.0, viewModel.photo().amount)
        assertNull(viewModel.photo().chosenStashSource)
    }

    @Test
    fun save_pickedStewStillLoading_logsNothingUntilItIsLoaded() = runTest {
        val viewModel = takePhoto()
        loadGate = CompletableDeferred()
        viewModel.pickFood(viewModel.photo().id, stew.id)

        assertTrue(viewModel.photo().isLoadingFood)
        viewModel.save(isTracked = true)
        assertEquals(emptyList(), loggedEntries())

        loadGate.complete(Unit)
        assertFalse(viewModel.photo().isLoadingFood)
        viewModel.save(isTracked = true)
        assertEquals(stew.snapshot.snapshot, loggedEntries().single().snapshot.snapshot)
    }

    @Test
    fun openPhoto_anotherFoodCanFitToo_isPointedOutUntilTheUserPicksOne() = runTest {
        server.answer = recognised(ham, 30.0, isUnsure = true)
        val viewModel = takePhoto()

        assertEquals(ham, viewModel.photo().food)
        assertTrue(viewModel.photo().isFoodUnsure)

        viewModel.pickFood(viewModel.photo().id, ham.id)

        assertFalse(viewModel.photo().isFoodUnsure)
    }

    @Test
    fun pickFood_hamChangedSinceThePhoto_showsTheChangedHam() = runTest {
        val viewModel = takePhoto()
        val changed = food(ham.id, "Smoked ham")
        loadable[ham.id] = changed

        viewModel.pickFood(viewModel.photo().id, ham.id)

        assertEquals(changed, viewModel.photo().food)
    }

    @Test
    fun readPhoto_againButUnreadable_keepsWhatTheUserFilledIn() = runTest {
        server.answer = Err(PhotoServerError.NoConnection)
        val viewModel = takePhoto()
        viewModel.pickFood(viewModel.photo().id, stew.id)
        viewModel.changeAmount(viewModel.photo().id, 200.0)

        server.answer = Ok(Recognition(photoId, RecognisedFood.UnknownMeal, null))
        viewModel.readPhoto(viewModel.photo().id)

        assertEquals(stew, viewModel.photo().food)
        assertEquals(200.0, viewModel.photo().amount)
    }

    @Test
    fun save_tappedTwice_logsTheFoodOnce() = runTest {
        val viewModel = takePhoto()
        val events = eventsOf(viewModel)
        eventStore.gate = CompletableDeferred()

        viewModel.save(isTracked = true)
        viewModel.save(isTracked = true)
        eventStore.gate.complete(Unit)

        assertEquals(1, loggedEntries().size)
        assertEquals(listOf<ScalePhotoUiEvent>(ScalePhotoUiEvent.Saved), events)
    }

    @Test
    fun openPhoto_unreadableWeight_isMarkedUntilTheUserEntersIt() = runTest {
        server.answer = recognised(ham, grams = null)
        val viewModel = takePhoto()

        assertEquals(ham, viewModel.photo().food)
        assertNull(viewModel.photo().amount)
        assertTrue(viewModel.photo().isWeightUnread)
        assertNull(viewModel.photo().measuredFood)

        viewModel.changeAmount(viewModel.photo().id, 30.0)

        assertFalse(viewModel.photo().isWeightUnread)
        assertEquals(grams(30.0), viewModel.photo().measuredFood?.quantity)
    }

    @Test
    fun openPhoto_unknownMealAt350g_keepsTheWeightForThePickedRecipe() = runTest {
        server.answer = Ok(Recognition(photoId, RecognisedFood.UnknownMeal, 350.grams))
        val viewModel = takePhoto()

        assertNull(viewModel.photo().food)
        assertEquals(350.0, viewModel.photo().amount)

        viewModel.pickFood(viewModel.photo().id, stew.id)

        assertEquals(stew.snapshot.snapshot, viewModel.photo().measuredFood?.snapshot)
        assertEquals(grams(350.0), viewModel.photo().measuredFood?.quantity)
    }

    @Test
    fun openPhoto_milkAt200g_isFilledInAs200Millilitres() = runTest {
        server.answer = recognised(milk, 200.0)

        assertEquals(
            FoodSnapshotQuantity.Volume(200.milliliters, null, null),
            takePhoto().photo().measuredFood?.quantity,
        )
    }

    @Test
    fun openPhoto_offline_canBeFilledInByHand() = runTest {
        server.answer = Err(PhotoServerError.NoConnection)
        val viewModel = takePhoto()
        assertEquals(PhotoReading.Failed(PhotoServerError.NoConnection), viewModel.photo().reading)

        viewModel.pickFood(viewModel.photo().id, stew.id)
        viewModel.changeAmount(viewModel.photo().id, 200.0)
        viewModel.save(isTracked = true)

        assertEquals(grams(200.0), loggedEntries().single().snapshot.quantity)
    }

    @Test
    fun pickScanned_barcodeOfOwnProduct_picksIt() = runTest {
        server.answer = Ok(Recognition(photoId, RecognisedFood.UnknownPackage, 80.grams))
        val viewModel = takePhoto()

        viewModel.pickScanned(viewModel.photo().id, "9")

        assertEquals(ownProduct, viewModel.photo().food)
        assertEquals(80.0, viewModel.photo().amount)
    }

    @Test
    fun pickScanned_textThatIsNoBarcode_isReportedAndKeepsTheFood() = runTest {
        val viewModel = takePhoto()

        viewModel.pickScanned(viewModel.photo().id, "https://example.com")

        assertEquals(ScalePhotoUiEvent.FoodUnavailable, viewModel.uiEvents.first())
        assertEquals(ham, viewModel.photo().food)
    }

    @Test
    fun save_threePhotos_logsAllForOneMealAndConfirmsEachPhoto() = runTest {
        val viewModel = takePhoto()
        viewModel.addNext(recognised(milk, 200.0))
        viewModel.addNext(Ok(Recognition(photoId, RecognisedFood.UnknownMeal, 350.grams)))
        val (first, second, third) = viewModel.state().photos.map { it.id }
        viewModel.pickFood(third, stew.id)
        viewModel.selectMeal(breakfast.id)
        val _ = viewModel.state()

        viewModel.save(isTracked = false)

        assertEquals(ScalePhotoUiEvent.Saved, viewModel.uiEvents.first())
        val entries = loggedEntries()
        assertEquals(listOf(first, second, third), entries.map { it.diaryEntryId })
        assertEquals(setOf<MealId?>(breakfast.id), entries.map { it.mealId }.toSet())
        assertEquals(
            listOf<PhotoUpdate>(
                PhotoUpdate.Confirm(photoId, ham.id, 30.grams, first),
                PhotoUpdate.Confirm(photoId, milk.id, 200.grams, second),
                PhotoUpdate.Confirm(photoId, stew.id, 350.grams, third),
            ),
            server.updates,
        )
        assertEquals(emptyMap(), storage.photos)
    }

    @Test
    fun save_serverCannotBeReached_savesAndConfirmsOnlyTheReadPhotoLater() = runTest {
        val viewModel = takePhoto()
        server.acceptsUpdates = false
        viewModel.addNext(Err(PhotoServerError.NoConnection))
        val (read, unread) = viewModel.state().photos.map { it.id }
        viewModel.pickFood(unread, stew.id)
        viewModel.changeAmount(unread, 200.0)
        val _ = viewModel.state()

        viewModel.save(isTracked = true)

        assertEquals(ScalePhotoUiEvent.Saved, viewModel.uiEvents.first())
        assertEquals(2, loggedEntries().size)
        assertEquals(
            listOf<PhotoUpdate>(PhotoUpdate.Confirm(photoId, ham.id, 30.grams, read)),
            updates.waiting.value,
        )
    }

    @Test
    fun removePhoto_oneOfTwo_logsOnlyTheOther() = runTest {
        val viewModel = takePhoto()
        viewModel.addNext(recognised(milk, 200.0))
        val (first, second) = viewModel.state().photos.map { it.id }

        viewModel.removePhoto(first)

        assertEquals(second, viewModel.photo().id)
        assertEquals(setOf(second), storage.photos.keys)
        viewModel.save(isTracked = true)
        assertEquals(second, loggedEntries().single().diaryEntryId)
    }

    @Test
    fun leave_unsavedPhotos_logsAndConfirmsNothing() = runTest {
        val viewModel = takePhoto()

        viewModel.leave()

        assertEquals(emptyList(), loggedEntries())
        assertEquals(100.0, hamLeft())
        assertEquals(emptyList<PhotoUpdate>(), server.updates)
        assertEquals(emptyMap(), storage.photos)
        assertNull(viewModel(savedState).uiState.value)
    }

    @Test
    fun addPhoto_firstOneIsStillRead_isReadAtOnceButSavingWaits() = runTest {
        val viewModel = takePhoto()
        val slow = CompletableDeferred<Unit>()
        server.gate = slow
        viewModel.readPhoto(viewModel.photo().id)
        server.gate = CompletableDeferred(Unit)

        viewModel.addNext(recognised(milk, 200.0))

        val photos = viewModel.state().photos
        assertEquals(PhotoReading.InProgress, photos.first().reading)
        assertEquals(milk, photos.last().food)
        viewModel.save(isTracked = true)
        assertEquals(emptyList(), loggedEntries())

        slow.complete(Unit)
        val _ = viewModel.state()
        viewModel.save(isTracked = true)
        assertEquals(2, loggedEntries().size)
    }

    @Test
    fun photoList_appRestored_keepsItAndReadsTheUnfinishedPhotoAgain() = runTest {
        val viewModel = takePhoto()
        viewModel.changeAmount(viewModel.photo().id, 45.0)
        server.gate = CompletableDeferred()
        viewModel.addNext(recognised(milk, 200.0))
        val before = viewModel.state().photos
        storage.photos[FoodDiaryEntryId()] = byteArrayOf(9)

        server.gate = CompletableDeferred(Unit)
        val restored = viewModel(savedState.copy()).state()

        assertEquals(before.map { it.id }, restored.photos.map { it.id })
        assertEquals(listOf<Double?>(45.0, 200.0), restored.photos.map { it.amount })
        assertEquals(before.map { it.id }.toSet(), storage.photos.keys)
    }

    @Test
    fun photoList_appRestoredWhileAnotherFoodWasLoading_doesNotGoBackToHam() = runTest {
        val viewModel = takePhoto()
        loadGate = CompletableDeferred()
        viewModel.pickFood(viewModel.photo().id, stew.id)
        val _ = viewModel.state()

        val restored = viewModel(savedState.copy()).photo()

        assertNull(restored.food)
        assertFalse(restored.isLoadingFood)
    }

    @Test
    fun save_listRestoredFromBeforeItWasSaved_doesNotLogItAgain() = runTest {
        val viewModel = takePhoto()
        val beforeSaving = savedState.copy()
        viewModel.save(isTracked = true)
        assertEquals(1, loggedEntries().size)

        val restored = viewModel(beforeSaving)
        val _ = restored.state()
        restored.save(isTracked = true)

        assertEquals(1, loggedEntries().size)
        assertEquals(70.0, hamLeft())
    }

    @Test
    fun save_nextPhotoStillBeingStored_waitsForIt() = runTest {
        val viewModel = takePhoto()
        storage.gate = CompletableDeferred()
        viewModel.addNext(recognised(milk, 200.0))

        viewModel.save(isTracked = true)
        assertEquals(emptyList(), loggedEntries())

        storage.gate.complete(Unit)
        val _ = viewModel.state()
        viewModel.save(isTracked = true)
        assertEquals(2, loggedEntries().size)
    }

    @Test
    fun addPhoto_diskFull_isReportedAndKeepsTheOtherPhoto() = runTest {
        val viewModel = takePhoto()
        val events = eventsOf(viewModel)
        storage.gate = CompletableDeferred()
        storage.gate.completeExceptionally(IOException("No space left"))

        viewModel.addNext(recognised(milk, 200.0))

        assertEquals(ham, viewModel.photo().food)
        assertEquals(listOf<ScalePhotoUiEvent>(ScalePhotoUiEvent.PhotoLost), events)
    }

    @Test
    fun removePhoto_stillBeingStored_isNotReportedAsLost() = runTest {
        val viewModel = takePhoto()
        val events = eventsOf(viewModel)
        storage.gate = CompletableDeferred()
        viewModel.addNext(recognised(milk, 200.0))

        viewModel.removePhoto(viewModel.state().photos.last().id)

        assertEquals(ham, viewModel.photo().food)
        assertEquals(emptyList(), events)
    }

    @Test
    fun photoList_appRestoredWithoutTheUnreadPhoto_reportsItAndKeepsTheRest() = runTest {
        val viewModel = takePhoto()
        server.gate = CompletableDeferred()
        viewModel.addNext(recognised(milk, 200.0))
        val (first, second) = viewModel.state().photos.map { it.id }
        val _ = storage.photos.remove(second)

        val restored = viewModel(savedState.copy())

        assertEquals(first, restored.photo().id)
        assertEquals(ScalePhotoUiEvent.PhotoLost, restored.uiEvents.first())
    }

    private fun TestScope.eventsOf(viewModel: ScalePhotoViewModel): List<ScalePhotoUiEvent> {
        val events = mutableListOf<ScalePhotoUiEvent>()
        backgroundScope.launch { viewModel.uiEvents.collect { events += it } }
        testScheduler.runCurrent()
        return events
    }

    /** What the system kept of the app when it closed it. */
    private fun SavedStateHandle.copy() = SavedStateHandle(keys().associateWith { get<String>(it) })

    context(scope: TestScope)
    private fun ScalePhotoViewModel.addNext(answer: Result<Recognition, PhotoServerError>) {
        server.answer = answer
        addPhoto(byteArrayOf(1, 2, 3))
        scope.testScheduler.runCurrent()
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

        listOf(ham, milk, stew, ownProduct).forEach { loadable[it.id] = it }
        val viewModel = viewModel(savedState)
        viewModel.addNext(server.answer)
        return viewModel
    }

    private fun TestScope.viewModel(savedState: SavedStateHandle): ScalePhotoViewModel {
        val credentials = FakeCredentialsRepository(credentials())
        val photoUpdates =
            PhotoUpdateService(
                server,
                credentials,
                updates,
                ReversingCrypto,
                Logger,
                backgroundScope,
            )
        val viewModel =
            ScalePhotoViewModel(
                photoReader =
                    ScalePhotoReader(server, credentials, ReversingCrypto, Logger, photoUpdates),
                photoUpdates = photoUpdates,
                photoStorage = storage,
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
                foodDiaryService = diaryService,
                stashService = stashService,
                mealPlanService = MealPlanService(eventStore, notifier),
                appProfileManager =
                    AppProfileManager(AccountService(eventStore, notifier), ActiveProfile(profile)),
                savedStateHandle = savedState,
                now = { fridayAt13 },
            )
        // Keeps the state up to date as the screen does.
        backgroundScope.launch { viewModel.uiState.collect {} }
        testScheduler.runCurrent()
        return viewModel
    }

    context(scope: TestScope)
    private fun ScalePhotoViewModel.state(): PhotoListUiState {
        scope.testScheduler.runCurrent()
        return checkNotNull(uiState.value)
    }

    context(_: TestScope)
    private fun ScalePhotoViewModel.photo(): ScalePhotoUiState = state().photos.single()

    private fun TestScope.loggedEntries(): List<FoodDiaryEntryCreatedEntryEvent> {
        testScheduler.runCurrent()
        return eventStore.stored.filterIsInstance<FoodDiaryEntryCreatedEntryEvent>()
    }

    private suspend fun TestScope.hamLeft(): Double {
        testScheduler.runCurrent()
        val batch = stashService.observeBatches().first().single()
        return batch.amountLeft.absoluteQuantity.forceWeight().grams
    }

    private val FoodToAdd.id: FoodSnapshotId.Tracked
        get() = snapshot.id as FoodSnapshotId.Tracked

    private fun recognised(food: FoodToAdd, grams: Double?, isUnsure: Boolean = false) =
        Ok(
            Recognition(
                photoId,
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
