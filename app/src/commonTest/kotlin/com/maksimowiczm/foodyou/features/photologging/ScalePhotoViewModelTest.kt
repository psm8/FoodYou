package com.maksimowiczm.foodyou.features.photologging

import androidx.lifecycle.SavedStateHandle
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.account.domain.ProfileAddedEvent
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.Quantity
import com.maksimowiczm.foodyou.common.domain.food.ServingQuantity
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.common.event.subscribe
import com.maksimowiczm.foodyou.features.diary.ActiveProfile
import com.maksimowiczm.foodyou.features.diary.NoReferences
import com.maksimowiczm.foodyou.features.stash.FakeBatchRepository
import com.maksimowiczm.foodyou.features.stash.FakeEventStore
import com.maksimowiczm.foodyou.features.stash.addFoods
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralApiError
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
import com.maksimowiczm.foodyou.photologging.domain.LooseFoodMatch
import com.maksimowiczm.foodyou.photologging.domain.PhotoPurpose
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdate
import com.maksimowiczm.foodyou.photologging.domain.RecognisedFood
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import com.maksimowiczm.foodyou.shared.ui.utility.formatCompact
import com.maksimowiczm.foodyou.stash.application.StashFoodDiarySynchronizer
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import com.maksimowiczm.foodyou.stash.domain.StashSource
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.assumedeating.StashComparison
import io.github.psm8.kcalibi.assumedeating.UseChoice
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import io.github.psm8.kcalibi.packaging.PackagingWeight
import io.github.psm8.kcalibi.packaging.PackagingWeightService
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

    private val bread = food(FoodSnapshotId.OpenFoodFacts("3"), "Bread")

    /** 100 g of bread and 35 g of ham. */
    private val sandwich =
        recipe("Sandwich", 1.0, listOf(bread.weighing(100.0), ham.weighing(35.0)))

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

    private val photoId = Uuid.random()
    private val updates = FakePhotoUpdateRepository()
    private val storage = FakeScalePhotoStorage()
    private val savedState = SavedStateHandle()
    private var listedFoods = listOf(ham, milk)
    private val server = FakePhotoServer(recognised(ham, 30.0))
    private val eventStore =
        FakeEventStore(
            "Account" to ProfileAddedEvent(profile),
            "MealPlan" to MealAddedEvent(breakfast),
            "MealPlan" to MealAddedEvent(lunch),
        )
    private val notifier = InMemoryEventNotifier()
    private var stashService = StashService(eventStore, notifier, FakeBatchRepository())
    private val mealPlanService = MealPlanService(eventStore, notifier)
    private val accountService = AccountService(eventStore, notifier)
    private val diaryService = FoodDiaryService(eventStore, notifier, NoReferences, NoReferences)

    private val packagingWeights = PackagingWeightService(eventStore, notifier)

    private var assumedEatingService = assumedEatingService()

    private fun assumedEatingService() =
        AssumedEatingService(
            eventStore,
            notifier,
            stashService,
            mealPlanService,
            accountService,
            diaryService,
        )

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
        viewModel.changeAmount(viewModel.photo().id, "45")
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
        viewModel.changeAmount(viewModel.photo().id, "200")

        server.answer =
            Ok(
                Recognition(
                    photoId,
                    RecognisedFood.UnknownMeal,
                    null,
                    isWithoutScale = false,
                    hasPackaging = false,
                )
            )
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

        viewModel.changeAmount(viewModel.photo().id, "30")

        assertFalse(viewModel.photo().isWeightUnread)
        assertEquals(grams(30.0), viewModel.photo().measuredFood?.quantity)
    }

    @Test
    fun openPhoto_unknownMealAt350g_keepsTheWeightForThePickedRecipe() = runTest {
        server.answer =
            Ok(
                Recognition(
                    photoId,
                    RecognisedFood.UnknownMeal,
                    350.grams,
                    isWithoutScale = false,
                    hasPackaging = false,
                )
            )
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
        viewModel.changeAmount(viewModel.photo().id, "200")
        viewModel.save(isTracked = true)

        assertEquals(grams(200.0), loggedEntries().single().snapshot.quantity)
    }

    @Test
    fun pickScanned_barcodeOfOwnProduct_picksIt() = runTest {
        server.answer =
            Ok(
                Recognition(
                    photoId,
                    RecognisedFood.UnknownPackage,
                    80.grams,
                    isWithoutScale = false,
                    hasPackaging = false,
                )
            )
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
        viewModel.addNext(
            Ok(
                Recognition(
                    photoId,
                    RecognisedFood.UnknownMeal,
                    350.grams,
                    isWithoutScale = false,
                    hasPackaging = false,
                )
            )
        )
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
                PhotoUpdate.Confirm(photoId, ham.id, 30.grams, first, PhotoPurpose.Eaten),
                PhotoUpdate.Confirm(photoId, milk.id, 200.grams, second, PhotoPurpose.Eaten),
                PhotoUpdate.Confirm(photoId, stew.id, 350.grams, third, PhotoPurpose.Eaten),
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
        viewModel.changeAmount(unread, "200")
        val _ = viewModel.state()

        viewModel.save(isTracked = true)

        assertEquals(ScalePhotoUiEvent.Saved, viewModel.uiEvents.first())
        assertEquals(2, loggedEntries().size)
        assertEquals(
            listOf<PhotoUpdate>(
                PhotoUpdate.Confirm(photoId, ham.id, 30.grams, read, PhotoPurpose.Eaten)
            ),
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
        viewModel.changeAmount(viewModel.photo().id, "45")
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
    private fun ScalePhotoViewModel.addNext(
        answer: Result<Recognition, PhotoServerError>,
        purpose: PhotoPurpose? = PhotoPurpose.Eaten,
    ) {
        server.answer = answer
        addPhoto(byteArrayOf(1, 2, 3))
        if (purpose != null) choosePurpose(state().photos.last().id, purpose)
        scope.testScheduler.runCurrent()
    }

    @Test
    fun save_fiveSandwichesOf130To140g_useUpABreadOf500g() = runTest {
        listedFoods = listOf(sandwich)
        fillStash(bread.weighing(500.0))

        // Less than five servings together, so by weight some bread would be left.
        listOf(130.0, 131.0, 133.0, 135.0, 140.0).forEach {
            server.answer = recognised(sandwich, it)
            photograph().save(isTracked = true)
            testScheduler.runCurrent()
        }

        assertEquals(5, loggedEntries().size)
        assertEquals(emptyList(), stashService.observeBatches().first())
    }

    @Test
    fun save_sandwichAt200g_takesEveryIngredientScaled() = runTest {
        listedFoods = listOf(sandwich)
        fillStash(bread.weighing(500.0), ham.weighing(100.0))
        server.answer = recognised(sandwich, 200.0)

        photograph().save(isTracked = true)

        testScheduler.runCurrent()
        val left = stashService.observeBatches().first().associate { it.snapshot.id to it.grams }
        assertEquals(500 - 200 * 100 / 135.0, left.getValue(bread.id), absoluteTolerance = 0.001)
        assertEquals(100 - 200 * 35 / 135.0, left.getValue(ham.id), absoluteTolerance = 0.001)
    }

    @Test
    fun chooseServing_sandwichAt137g_switchesBetweenServingAndWeight() = runTest {
        listedFoods = listOf(sandwich)
        server.answer = recognised(sandwich, 137.0)
        val viewModel = photograph()
        assertEquals(ServingQuantity(1.0), viewModel.photo().loggedQuantity)

        viewModel.chooseServing(viewModel.photo().id, false)
        assertEquals(137.grams.toAbsoluteQuantity(), viewModel.photo().loggedQuantity)

        viewModel.chooseServing(viewModel.photo().id, true)
        assertEquals(ServingQuantity(1.0), viewModel.photo().loggedQuantity)
    }

    @Test
    fun pickFood_weightChosenForSandwich_isForgottenForAnotherRecipe() = runTest {
        val toast = recipe("Toast", 1.0, listOf(bread.weighing(135.0)))
        loadable[toast.id] = toast
        listedFoods = listOf(sandwich)
        server.answer = recognised(sandwich, 137.0)
        val viewModel = photograph()
        viewModel.chooseServing(viewModel.photo().id, false)

        viewModel.pickFood(viewModel.photo().id, toast.id)

        assertEquals(ServingQuantity(1.0), viewModel.photo().loggedQuantity)
    }

    @Test
    fun changeAmount_unusableTextWithoutAScale_blocksSavingUntilTheFieldIsBlank() = runTest {
        listedFoods = listOf(sandwich)
        server.answer = recognised(sandwich, grams = null, isWithoutScale = true)
        val viewModel = photograph()

        viewModel.changeAmount(viewModel.photo().id, "200,5")
        assertNull(viewModel.photo().foodToSave)

        viewModel.changeAmount(viewModel.photo().id, "")
        assertEquals(ServingQuantity(1.0), viewModel.photo().foodToSave?.quantity?.toQuantity())
    }

    @Test
    fun changeAmount_to200gAfterServingWasChosen_logsTheWeight() = runTest {
        listedFoods = listOf(sandwich)
        server.answer = recognised(sandwich, 137.0)
        val viewModel = photograph()
        viewModel.chooseServing(viewModel.photo().id, true)

        viewModel.changeAmount(viewModel.photo().id, "200")

        assertEquals(200.grams.toAbsoluteQuantity(), viewModel.photo().loggedQuantity)
    }

    @Test
    fun changeAmount_sameAmountWhenTheFormReopens_keepsTheChosenWeight() = runTest {
        listedFoods = listOf(sandwich)
        server.answer = recognised(sandwich, 137.0)
        val viewModel = photograph()
        viewModel.chooseServing(viewModel.photo().id, false)

        viewModel.changeAmount(viewModel.photo().id, "137")

        assertEquals(137.grams.toAbsoluteQuantity(), viewModel.photo().loggedQuantity)
    }

    @Test
    fun readPhoto_againReadsAnotherWeight_forgetsTheChosenServing() = runTest {
        listedFoods = listOf(sandwich)
        loadable[sandwich.id] = sandwich
        server.answer = Err(PhotoServerError.NoConnection)
        val viewModel = photograph()
        viewModel.pickFood(viewModel.photo().id, sandwich.id)
        viewModel.changeAmount(viewModel.photo().id, "137")
        viewModel.chooseServing(viewModel.photo().id, true)

        server.answer = recognised(sandwich, 200.0)
        viewModel.readPhoto(viewModel.photo().id)

        assertEquals(200.grams.toAbsoluteQuantity(), viewModel.photo().loggedQuantity)
    }

    @Test
    fun openPhoto_looseTomatoAt120g_selectsTheBestMatchAndOffersTheOther() = runTest {
        lookUpGate.complete(Unit)
        server.answer =
            Ok(
                Recognition(
                    photoId,
                    RecognisedFood.Loose("tomato"),
                    120.grams,
                    isWithoutScale = false,
                    hasPackaging = false,
                )
            )
        val viewModel = takePhoto()

        assertEquals(rawTomato, viewModel.photo().food)
        assertEquals(grams(120.0), viewModel.photo().foodToSave?.quantity)
        assertFalse(viewModel.photo().isFoodUnsure)
        assertEquals(listOf(driedTomato.id), viewModel.photo().otherMatches.map { it.id })

        viewModel.pickFood(viewModel.photo().id, driedTomato.id)

        assertEquals(driedTomato, viewModel.photo().food)
        assertEquals(grams(120.0), viewModel.photo().foodToSave?.quantity)
        assertEquals(listOf(rawTomato.id), viewModel.photo().otherMatches.map { it.id })
    }

    @Test
    fun openPhoto_onlyAPlainTomatoForACherryTomato_isPointedOutUntilTheUserPicksOne() = runTest {
        lookUpGate.complete(Unit)
        server.answer =
            Ok(
                Recognition(
                    photoId,
                    RecognisedFood.Loose("cherry tomato"),
                    12.grams,
                    isWithoutScale = false,
                    hasPackaging = false,
                )
            )
        val viewModel = takePhoto()

        assertEquals(rawTomato, viewModel.photo().food)
        assertTrue(viewModel.photo().isFoodUnsure)

        viewModel.pickFood(viewModel.photo().id, rawTomato.id)

        assertFalse(viewModel.photo().isFoodUnsure)
    }

    @Test
    fun save_tomatoStillLookedUpAfterStewWasPicked_doesNotLogTheStew() = runTest {
        server.answer = Err(PhotoServerError.NoConnection)
        val viewModel = takePhoto()
        viewModel.pickFood(viewModel.photo().id, stew.id)
        server.answer =
            Ok(
                Recognition(
                    photoId,
                    RecognisedFood.Loose("tomato"),
                    120.grams,
                    isWithoutScale = false,
                    hasPackaging = false,
                )
            )
        viewModel.readPhoto(viewModel.photo().id)

        assertTrue(viewModel.photo().isLoadingFood)
        viewModel.save(isTracked = true)
        assertEquals(emptyList(), loggedEntries())

        lookUpGate.complete(Unit)
        assertEquals(rawTomato, viewModel.photo().food)
        viewModel.save(isTracked = true)
        assertEquals(rawTomato.snapshot.snapshot, loggedEntries().single().snapshot.snapshot)
    }

    @Test
    fun openPhoto_looseFoodInNoDatabase_saysSoAndKeepsTheWeightForThePickedFood() = runTest {
        lookUpGate.complete(Unit)
        server.answer =
            Ok(
                Recognition(
                    photoId,
                    RecognisedFood.Loose("durian"),
                    120.grams,
                    isWithoutScale = false,
                    hasPackaging = false,
                )
            )
        val viewModel = takePhoto()

        assertEquals(ScalePhotoUiEvent.FoodNotFound, viewModel.uiEvents.first())
        assertNull(viewModel.photo().food)
        assertEquals(120.0, viewModel.photo().amount)

        viewModel.pickFood(viewModel.photo().id, stew.id)

        assertEquals(grams(120.0), viewModel.photo().foodToSave?.quantity)
    }

    @Test
    fun openPhoto_searchForLooseFoodFails_saysThatItFailedAndKeepsTheWeight() = runTest {
        lookUpGate.complete(Unit)
        looseFoodSearchError = FoodDataCentralApiError.RateLimitExceeded()
        server.answer =
            Ok(
                Recognition(
                    photoId,
                    RecognisedFood.Loose("durian"),
                    120.grams,
                    isWithoutScale = false,
                    hasPackaging = false,
                )
            )
        val viewModel = takePhoto()

        assertEquals(
            ScalePhotoUiEvent.FoodSearchFailed(looseFoodSearchError!!),
            viewModel.uiEvents.first(),
        )
        assertEquals(120.0, viewModel.photo().amount)
        assertFalse(viewModel.photo().isLoadingFood)
    }

    @Test
    fun leftoverCheck_ham500gAt120g_logs380gAndLeaves120gOnceConfirmed() = runTest {
        fillStash(ham.weighing(500.0))
        server.answer = recognised(ham, 120.0)
        val viewModel = photograph(purpose = null)
        assertEquals(PhotoPurpose.Left, viewModel.photo().purposeAndStash?.purpose)
        assertEquals(emptyList(), loggedEntries())

        repeat(2) { viewModel.save(isTracked = true) }

        assertEquals(ScalePhotoUiEvent.Saved, viewModel.uiEvents.first())
        assertEquals(listOf(grams(380.0)), loggedEntries().map { it.snapshot.quantity })
        assertEquals(120.0, hamLeft())
        assertEquals(
            listOf<PhotoUpdate>(
                PhotoUpdate.Confirm(photoId, ham.id, 120.grams, null, PhotoPurpose.Left)
            ),
            server.updates,
        )
    }

    @Test
    fun leftoverCheck_anotherFoodPicked_meaningFollowsItUntilTheUserChoosesOne() = runTest {
        val viewModel = takePhoto(purpose = null)
        val id = viewModel.photo().id

        viewModel.pickFood(id, stew.id)
        assertEquals(PhotoPurpose.New, viewModel.photo().purposeAndStash?.purpose)

        viewModel.choosePurpose(id, PhotoPurpose.Eaten)
        viewModel.pickFood(id, ham.id)
        assertEquals(PhotoPurpose.Eaten, viewModel.photo().purposeAndStash?.purpose)
    }

    @Test
    fun leftoverCheck_looseTomatoThatWasLookedUp_isAddedAsNewOnceItIsSaidHowLongItLasts() =
        runTest {
            lookUpGate.complete(Unit)
            server.answer =
                Ok(
                    Recognition(
                        photoId,
                        RecognisedFood.Loose("tomato"),
                        120.grams,
                        isWithoutScale = false,
                        hasPackaging = false,
                    )
                )
            val viewModel = takePhoto(purpose = null)
            val id = viewModel.photo().id
            assertEquals(PhotoPurpose.New, viewModel.photo().purposeAndStash?.purpose)
            assertFalse(viewModel.state().canSave)
            val aWeek = UseChoice(UsePeriod.Days(7))

            viewModel.setPurchase(id, Purchase(rawTomato.weighing(120.0), aWeek, UseChoice()))
            assertTrue(viewModel.state().canSave)
            // The answer was for less food, so it has to be given again.
            viewModel.changeAmount(id, "150")
            assertFalse(viewModel.state().canSave)
            viewModel.setPurchase(
                id,
                Purchase(rawTomato.weighing(150.0), UseChoice(), UseChoice()),
            )
            val _ = viewModel.state()
            viewModel.save(isTracked = true)

            assertEquals(ScalePhotoUiEvent.Saved, viewModel.uiEvents.first())
            assertEquals(emptyList(), loggedEntries())
            val tomato = stashService.observeBatches().first().last()
            assertEquals(rawTomato.weighing(150.0), tomato.snapshot)
            assertEquals(
                aWeek.period,
                assumedEatingService.observeHabits().first().choiceFor(rawTomato.id).period,
            )
            assertEquals(
                listOf<PhotoUpdate>(
                    PhotoUpdate.Confirm(photoId, rawTomato.id, 150.grams, null, PhotoPurpose.New)
                ),
                server.updates,
            )
        }

    @Test
    fun leftoverCheck_30gOfHamThrownAway_leaves70gAndLogsNothing() = runTest {
        val viewModel = takePhoto(purpose = null)

        viewModel.choosePurpose(viewModel.photo().id, PhotoPurpose.ThrownAway)
        val _ = viewModel.state()
        viewModel.save(isTracked = true)

        assertEquals(70.0, hamLeft())
        assertEquals(emptyList(), loggedEntries())
    }

    @Test
    fun leftoverCheck_leftOfFoodInNoStash_cannotBeSaved() = runTest {
        val viewModel = takePhoto(purpose = null)
        val id = viewModel.photo().id
        viewModel.choosePurpose(id, PhotoPurpose.Left)
        assertTrue(viewModel.state().canSave)

        viewModel.pickFood(id, stew.id)

        assertFalse(viewModel.state().canSave)
    }

    @Test
    fun leftoverCheck_offline_canBeFilledInByHand() = runTest {
        server.answer = Err(PhotoServerError.NoConnection)
        val viewModel = takePhoto(purpose = null)
        val id = viewModel.photo().id

        viewModel.pickFood(id, ham.id)
        viewModel.changeAmount(id, "60")
        val _ = viewModel.state()
        viewModel.save(isTracked = true)

        assertEquals(60.0, hamLeft())
        assertEquals(emptyList(), server.updates)
    }

    @Test
    fun leftoverCheck_appRestored_keepsWhatTheUserChose() = runTest {
        val viewModel = takePhoto(purpose = null)
        val work = StashId()
        stashService.handle(StashListCommand.Create(work, "Work"))
        val id = viewModel.photo().id
        viewModel.choosePurpose(id, PhotoPurpose.New)
        viewModel.chooseStash(id, work)
        viewModel.setPurchase(id, Purchase(ham.weighing(30.0), UseChoice(), UseChoice()))
        val before = viewModel.photo()

        val restored = viewModel(savedState.copy()).photo()

        assertEquals(work, restored.purposeAndStash?.stash?.id)
        assertEquals(before.purposeAndStash, restored.purposeAndStash)
        assertEquals(before.foodToSave, restored.foodToSave)
    }

    @Test
    fun leftoverCheck_moreLeftThanTheEatenHamLeaves_isPointedOut() = runTest {
        fillStash(ham.weighing(500.0))
        server.answer = recognised(ham, 450.0)
        val viewModel = photograph(purpose = null)
        assertEquals(false, viewModel.photo().comparison?.isMore)

        viewModel.addNext(recognised(ham, 100.0), PhotoPurpose.Eaten)

        val (left, eaten) = viewModel.state().photos
        assertEquals(StashComparison(400.grams, isMore = true), left.comparison)
        assertNull(eaten.comparison)
    }

    @Test
    fun leftoverCheck_newSandwichesTakeHam_theRestIsComparedWithWhatTheyLeave() = runTest {
        fillStash(ham.weighing(500.0))
        server.answer = recognised(sandwich, 270.0)
        listedFoods = listOf(sandwich, ham)
        val viewModel = photograph(PhotoPurpose.New)
        val twoSandwiches = checkNotNull(viewModel.photo().foodToSave)
        viewModel.setPurchase(
            viewModel.photo().id,
            Purchase(twoSandwiches, UseChoice(), UseChoice(), takesIngredients = true),
        )

        viewModel.addNext(recognised(ham, 430.0), PhotoPurpose.Left)

        val state = viewModel.state()
        val (new, left) = state.photos
        assertEquals(emptyList(), state.cookedBefore(new))
        assertEquals(listOf(twoSandwiches), state.cookedBefore(left))
        assertEquals(430.0, checkNotNull(left.comparison).expected.grams, 0.01)
        viewModel.save(isTracked = true)
        assertEquals(ScalePhotoUiEvent.Saved, viewModel.uiEvents.first())
        assertEquals(emptyList(), loggedEntries())
    }

    @Test
    fun leftoverCheck_newStewSaved_theClosingScreenStaysAsItWas() = runTest {
        server.answer = Err(PhotoServerError.NoConnection)
        val viewModel = takePhoto(purpose = null)
        val id = viewModel.photo().id
        viewModel.pickFood(id, stew.id)
        viewModel.changeAmount(id, "200")
        viewModel.setPurchase(id, Purchase(stew.weighing(200.0), UseChoice(), UseChoice()))
        val before = viewModel.photo()

        viewModel.save(isTracked = true)

        assertEquals(ScalePhotoUiEvent.Saved, viewModel.uiEvents.first())
        assertEquals(2, stashService.observeBatches().first().size)
        assertEquals(before, viewModel.photo())
    }

    @Test
    fun leftoverCheck_newStewMissingInTheStashList_isBackOnceTheListIsRestored() = runTest {
        server.answer = Err(PhotoServerError.NoConnection)
        val viewModel = takePhoto(purpose = null)
        val id = viewModel.photo().id
        viewModel.pickFood(id, stew.id)
        viewModel.changeAmount(id, "200")
        viewModel.setPurchase(id, Purchase(stew.weighing(200.0), UseChoice(), UseChoice()))
        val beforeSaving = savedState.copy()
        val _ = viewModel.state()
        viewModel.save(isTracked = true)
        assertEquals(ScalePhotoUiEvent.Saved, viewModel.uiEvents.first())

        // As if the app was killed before the stash list was updated.
        stashService = StashService(eventStore, notifier, FakeBatchRepository())
        assumedEatingService = assumedEatingService()
        val restored = viewModel(beforeSaving)

        assertTrue(restored.photo().isSaved)
        assertEquals(
            listOf(stew.weighing(200.0)),
            stashService.observeBatches().first().map { it.snapshot },
        )
    }

    @Test
    fun leftoverCheck_appKilledAfterAllHamWasThrownAway_theRestoredListCanBeSaved() = runTest {
        fillStash(ham.weighing(30.0))
        server.answer = recognised(ham, 30.0)
        val viewModel = photograph(PhotoPurpose.ThrownAway)
        val beforeSaving = savedState.copy()
        viewModel.save(isTracked = true)
        assertEquals(emptyList(), stashService.observeBatches().first())

        val restored = viewModel(beforeSaving)
        assertTrue(restored.photo().isSaved)
        assertTrue(restored.state().canSave)
        restored.save(isTracked = true)

        assertEquals(ScalePhotoUiEvent.Saved, restored.uiEvents.first())
        assertEquals(emptyList(), loggedEntries())
    }

    @Test
    fun packaging_hamLeftAt82gInA12gPack_logs430gAndLeaves70g() = runTest {
        fillStash(ham.weighing(500.0))
        packagingWeights.set(PackagingWeight(ham.id, 12.grams))
        server.answer = recognised(ham, 82.0, hasPackaging = true)
        val viewModel = photograph(purpose = null)
        assertEquals(82.0, viewModel.photo().amount)
        assertEquals(70.grams, viewModel.photo().packaging?.foodWeight)

        viewModel.save(isTracked = true)

        assertEquals(ScalePhotoUiEvent.Saved, viewModel.uiEvents.first())
        assertEquals(listOf(grams(430.0)), loggedEntries().map { it.snapshot.quantity })
        assertEquals(70.0, hamLeft())
        assertEquals(
            listOf<PhotoUpdate>(
                PhotoUpdate.Confirm(photoId, ham.id, 70.grams, null, PhotoPurpose.Left)
            ),
            server.updates,
        )
    }

    @Test
    fun packaging_hamEatenAt82gInA12gPack_logs70gAndLeaves30g() = runTest {
        packagingWeights.set(PackagingWeight(ham.id, 12.grams))
        server.answer = recognised(ham, 82.0, hasPackaging = true)

        takePhoto().save(isTracked = true)

        assertEquals(grams(70.0), loggedEntries().single().snapshot.quantity)
        assertEquals(30.0, hamLeft())
    }

    @Test
    fun packaging_hamThrownAwayAt82gInA12gPack_leaves30gAndLogsNothing() = runTest {
        packagingWeights.set(PackagingWeight(ham.id, 12.grams))
        server.answer = recognised(ham, 82.0, hasPackaging = true)

        takePhoto(PhotoPurpose.ThrownAway).save(isTracked = true)

        assertEquals(30.0, hamLeft())
        assertEquals(emptyList(), loggedEntries())
    }

    @Test
    fun packaging_newHamAt82gInA12gPack_adds70g() = runTest {
        packagingWeights.set(PackagingWeight(ham.id, 12.grams))
        server.answer = recognised(ham, 82.0, hasPackaging = true)
        val viewModel = takePhoto(PhotoPurpose.New)
        val id = viewModel.photo().id

        viewModel.setPurchase(id, Purchase(ham.weighing(70.0), UseChoice(), UseChoice()))
        val _ = viewModel.state()
        viewModel.save(isTracked = true)

        assertEquals(ScalePhotoUiEvent.Saved, viewModel.uiEvents.first())
        assertEquals(
            listOf(100.0, 70.0),
            stashService.observeBatches().first().map { it.grams },
        )
    }

    @Test
    fun packaging_switchedOff_uses82gUntilAnotherFoodIsPicked() = runTest {
        packagingWeights.set(PackagingWeight(ham.id, 12.grams))
        packagingWeights.set(PackagingWeight(stew.id, 20.grams))
        server.answer = recognised(ham, 82.0, hasPackaging = true)
        val viewModel = takePhoto()
        val id = viewModel.photo().id

        viewModel.chooseSubtraction(id, false)
        assertEquals(grams(82.0), viewModel.photo().foodToSave?.quantity)

        viewModel.pickFood(id, stew.id)
        assertEquals(grams(62.0), viewModel.photo().foodToSave?.quantity)
    }

    @Test
    fun packaging_noneSeen_isSubtractedOnlyOnceTheUserTurnsItOn() = runTest {
        packagingWeights.set(PackagingWeight(ham.id, 12.grams))
        server.answer = recognised(ham, 82.0, hasPackaging = false)
        val viewModel = takePhoto()
        assertEquals(grams(82.0), viewModel.photo().foodToSave?.quantity)

        viewModel.chooseSubtraction(viewModel.photo().id, true)

        assertEquals(grams(70.0), viewModel.photo().foodToSave?.quantity)
    }

    @Test
    fun packaging_turnedOnBeforeARetryThatSeesNone_staysOn() = runTest {
        packagingWeights.set(PackagingWeight(ham.id, 12.grams))
        server.answer = Err(PhotoServerError.NoConnection)
        val viewModel = takePhoto()
        val id = viewModel.photo().id
        viewModel.pickFood(id, ham.id)
        viewModel.changeAmount(id, "82")
        assertEquals(grams(82.0), viewModel.photo().foodToSave?.quantity)
        viewModel.chooseSubtraction(id, true)
        assertEquals(grams(70.0), viewModel.photo().foodToSave?.quantity)

        server.answer = recognised(ham, 82.0, hasPackaging = false)
        viewModel.readPhoto(id)

        assertEquals(grams(70.0), viewModel.photo().foodToSave?.quantity)
    }

    @Test
    fun packaging_misread62gCorrectedTo82g_is70gUnlessSwitchedOff() = runTest {
        packagingWeights.set(PackagingWeight(ham.id, 12.grams))
        server.answer = recognised(ham, 62.0, hasPackaging = true)
        val viewModel = takePhoto()
        val id = viewModel.photo().id

        viewModel.changeAmount(id, "82")
        assertEquals(grams(70.0), viewModel.photo().foodToSave?.quantity)

        viewModel.chooseSubtraction(id, false)
        viewModel.changeAmount(id, "83")
        assertEquals(grams(83.0), viewModel.photo().foodToSave?.quantity)
    }

    @Test
    fun packaging_weightRoundedWhenTheFormOpens_isStillSubtracted() = runTest {
        packagingWeights.set(PackagingWeight(ham.id, 12.grams))
        server.answer = recognised(ham, 82.214, hasPackaging = true)
        val viewModel = takePhoto()

        viewModel.changeAmount(viewModel.photo().id, 82.214.formatCompact())

        val weight = viewModel.photo().foodToSave?.quantity?.absoluteQuantity?.forceWeight()
        assertEquals(70.21, checkNotNull(weight).grams, absoluteTolerance = 0.001)
    }

    @Test
    fun packaging_3gLessThanTheStashHasWithoutThePack_countsAsNothingEaten() = runTest {
        fillStash(ham.weighing(73.0))
        packagingWeights.set(PackagingWeight(ham.id, 12.grams))
        server.answer = recognised(ham, 82.0, hasPackaging = true)
        val viewModel = photograph(purpose = null)
        assertEquals(StashComparison(73.grams, isMore = false), viewModel.photo().comparison)

        viewModel.save(isTracked = true)

        assertEquals(emptyList(), loggedEntries())
        assertEquals(73.0, hamLeft())
    }

    @Test
    fun enterPackagingWeight_countsForEveryPhotoOfHamAndIsStoredOnlyOnceConfirmed() = runTest {
        fillStash(ham.weighing(500.0))
        server.answer = recognised(ham, 82.0, hasPackaging = true)
        val viewModel = photograph(purpose = null)
        viewModel.addNext(recognised(ham, 112.0, hasPackaging = true), purpose = null)
        viewModel.addNext(recognised(milk, 200.0, hasPackaging = true))

        viewModel.enterPackagingWeight(viewModel.state().photos.first().id, 12.grams)

        assertEquals(
            listOf<Weight?>(70.grams, 100.grams, 200.grams),
            viewModel.state().photos.map { it.packaging?.foodWeight },
        )
        assertNull(packagingWeights.observe().first().of(ham.id))
        viewModel.save(isTracked = true)
        assertEquals(ScalePhotoUiEvent.Saved, viewModel.uiEvents.first())
        assertEquals(12.grams, packagingWeights.observe().first().of(ham.id))
        assertNull(packagingWeights.observe().first().of(milk.id))
        assertEquals(170.0, hamLeft())
    }

    @Test
    fun enterPackagingWeight_none_uses82gAndForgetsTheStoredOneOnceConfirmed() = runTest {
        packagingWeights.set(PackagingWeight(ham.id, 12.grams))
        server.answer = recognised(ham, 82.0, hasPackaging = true)
        val viewModel = takePhoto()

        viewModel.enterPackagingWeight(viewModel.photo().id, null)

        assertEquals(grams(82.0), viewModel.photo().foodToSave?.quantity)
        viewModel.save(isTracked = true)
        assertEquals(ScalePhotoUiEvent.Saved, viewModel.uiEvents.first())
        assertNull(packagingWeights.observe().first().of(ham.id))
    }

    @Test
    fun enterPackagingWeight_listLeft_isNotStored() = runTest {
        server.answer = recognised(ham, 82.0, hasPackaging = true)
        val viewModel = takePhoto()
        viewModel.enterPackagingWeight(viewModel.photo().id, 12.grams)

        viewModel.leave()
        testScheduler.runCurrent()

        assertNull(packagingWeights.observe().first().of(ham.id))
    }

    @Test
    fun packaging_appRestored_keepsTheEnteredWeightAndTheSwitch() = runTest {
        server.answer = recognised(ham, 82.0, hasPackaging = true)
        val viewModel = takePhoto()
        viewModel.addNext(recognised(ham, 112.0, hasPackaging = true))
        val (first, second) = viewModel.state().photos.map { it.id }
        viewModel.enterPackagingWeight(first, 12.grams)
        viewModel.chooseSubtraction(second, false)
        val _ = viewModel.state()

        val restored = viewModel(savedState.copy()).state().photos

        assertEquals(
            listOf<FoodSnapshotQuantity?>(grams(70.0), grams(112.0)),
            restored.map { it.foodToSave?.quantity },
        )
        assertEquals(listOf<Weight?>(12.grams, 12.grams), restored.map { it.packagingWeight })
    }

    /** A photo taken on Friday at 13:00 with 100 g of ham in the stash since Monday. */
    private suspend fun TestScope.takePhoto(
        purpose: PhotoPurpose? = PhotoPurpose.Eaten
    ): ScalePhotoViewModel {
        fillStash(ham.snapshot)
        listOf(ham, milk, stew, ownProduct, rawTomato, driedTomato).forEach {
            loadable[it.id] = it
        }
        return photograph(purpose)
    }

    /** Food in the stash since Monday, which follows the diary. */
    private suspend fun TestScope.fillStash(vararg foods: MeasuredFoodSnapshot) {
        val _ =
            notifier.subscribe(
                backgroundScope,
                StashFoodDiarySynchronizer(stashService, diaryService),
            )
        testScheduler.runCurrent()
        stashService.addFoods(foods.toList(), stashId = null, addedAt = monday.instant())
    }

    private fun TestScope.photograph(
        purpose: PhotoPurpose? = PhotoPurpose.Eaten
    ): ScalePhotoViewModel {
        val viewModel = viewModel(savedState)
        viewModel.addNext(server.answer, purpose)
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
                loadListedFoods = { listedFoods },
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
                assumedEatingService = assumedEatingService,
                packagingWeightService = packagingWeights,
                stashService = stashService,
                mealPlanService = mealPlanService,
                appProfileManager = AppProfileManager(accountService, ActiveProfile(profile)),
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
        return stashService.observeBatches().first().single().grams
    }

    private val Batch.grams: Double
        get() = amountLeft.absoluteQuantity.forceWeight().grams

    private val ScalePhotoUiState.loggedQuantity: Quantity?
        get() = measuredFood?.quantity?.toQuantity()

    private fun FoodToAdd.toMatch() = LooseFoodMatch(id, snapshot.snapshot.name)

    private val FoodToAdd.id: FoodSnapshotId.Tracked
        get() = snapshot.id as FoodSnapshotId.Tracked

    private fun recognised(
        food: FoodToAdd,
        grams: Double?,
        isUnsure: Boolean = false,
        isWithoutScale: Boolean = false,
        hasPackaging: Boolean = false,
    ) =
        Ok(
            Recognition(
                photoId,
                RecognisedFood.Listed(food.id, isUnsure),
                grams?.grams,
                isWithoutScale,
                hasPackaging,
            )
        )

    private fun meal(name: String, from: Int, until: Int) =
        Meal(
            name = name,
            timeWindow = Meal.TimeWindow.Range(LocalTime(from, 0), LocalTime(until, 0)),
        )

    private fun LocalDateTime.instant() = toInstant(TimeZone.currentSystemDefault())

    private fun FoodToAdd.weighing(amount: Double) = snapshot.copy(quantity = grams(amount))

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
