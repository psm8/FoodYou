package io.github.psm8.kcalibi.features.stash

import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.AccountCommand
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.common.event.subscribe
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCreatedEntryEvent
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealAddedEvent
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.ChosenPlan
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import io.github.psm8.kcalibi.stash.application.StashFoodDiarySynchronizer
import io.github.psm8.kcalibi.stash.application.StashService
import io.github.psm8.kcalibi.stash.domain.Batch
import io.github.psm8.kcalibi.stash.domain.BatchAmountCorrectedEvent
import io.github.psm8.kcalibi.stash.domain.BatchId
import io.github.psm8.kcalibi.stash.domain.StashCorrectionReason
import io.github.psm8.kcalibi.stash.domain.StashId
import io.github.psm8.kcalibi.stash.domain.StashListCommand
import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class BatchDialogViewModelTest {
    private val monday = LocalDateTime(2026, 1, 5, 18, 0)
    private val fridayAt1230 = LocalDateTime(2026, 1, 9, 12, 30)
    private val fridayAt13 = LocalDateTime(2026, 1, 9, 13, 0)
    private var now = fridayAt13
    private val profile =
        Profile(
            name = "Me",
            avatar = Profile.Avatar.Predefined(Profile.Avatar.Predefined.Variant.Man),
        )
    private val breakfast = meal("Breakfast", from = 7, until = 9)
    private val lunch = meal("Lunch", from = 12, until = 14)

    private val eventStore =
        FakeEventStore("MealPlan" to MealAddedEvent(breakfast), "MealPlan" to MealAddedEvent(lunch))
    private val notifier = InMemoryEventNotifier()
    private val stashService = StashService(eventStore, notifier, FakeBatchRepository())
    private val diaryService = FoodDiaryService(eventStore, notifier, NoReferences, NoReferences)
    private val mealPlanService = MealPlanService(eventStore, notifier)
    private val accountService = AccountService(eventStore, notifier)
    private val assumedEatingService =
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
    fun save_200gAddedAt1230To150gEatenAt13_logs50gForLunchTodayAndLeaves150g() = runTest {
        val viewModel = openCheese(addedAt = fridayAt1230)

        viewModel.save(grams(150), isTracked = true)

        val entry = loggedEntries().single()
        assertEquals(cheese(50), entry.snapshot)
        assertEquals(setOf(profile.id), entry.profileIds)
        assertEquals(lunch.id, entry.mealId)
        assertEquals(fridayAt13.instant(), entry.entryTimestamp)
        assertEquals(grams(150), left())
    }

    @Test
    fun eat_otherDayAndMealChosen_logsTheFoodThere() = runTest {
        val viewModel = openCheese()
        val wednesday = LocalDateTime(2026, 1, 7, 13, 0)
        viewModel.openToEat(batch()!!.id)

        viewModel.selectMeal(breakfast.id)
        viewModel.selectDateTime(wednesday)
        testScheduler.runCurrent()
        viewModel.eat(cheese(50), isTracked = true)

        val entry = loggedEntries().single()
        assertEquals(breakfast.id, entry.mealId)
        assertEquals(wednesday.instant(), entry.entryTimestamp)
        assertEquals(grams(150), left())
    }

    @Test
    fun save_eatenFromFoodForAWeekOfLunches_logsItOverPastMealsAndLeavesTheOtherBatch() = runTest {
        val viewModel = openCheese()
        viewModel.close()
        val forAWeek = addCheeseForAWeekOfLunches()
        viewModel.openToCorrect(forAWeek)
        testScheduler.runCurrent()

        viewModel.save(grams(220), isTracked = true)

        // The lunches from Monday to Thursday.
        assertEquals(List(4) { cheese(20) }, loggedEntries().map { it.snapshot })
        assertEquals(setOf(lunch.id), loggedEntries().map { it.mealId }.toSet())
        assertEquals(listOf(grams(200), grams(220)), leftInEach())
    }

    @Test
    fun save_foodForAWeekOfLunchesThrownAway_logsNothingAndSpreadsTheRestFromToday() = runTest {
        val viewModel = openCheese()
        viewModel.close()
        viewModel.openToCorrect(addCheeseForAWeekOfLunches())
        testScheduler.runCurrent()

        viewModel.selectReason(CorrectionReason.ThrownAway)
        viewModel.save(grams(60), isTracked = true)

        assertEquals(emptyList(), loggedEntries())
        assertEquals(listOf(grams(200), grams(60)), leftInEach())
        // The lunches from Friday to Sunday.
        assertEquals(listOf(9 to 20, 10 to 20, 11 to 20), portions())
    }

    @Test
    fun save_foodForAWeekOfLunchesCountedWrong_staysSpreadFromThePurchase() = runTest {
        val viewModel = openCheese()
        viewModel.close()
        viewModel.openToCorrect(addCheeseForAWeekOfLunches())
        testScheduler.runCurrent()

        viewModel.selectReason(CorrectionReason.WrongCount)
        viewModel.save(grams(210), isTracked = true)

        assertEquals((5..11).map { it to 30 }, portions())
    }

    @Test
    fun save_foodForAWeekOfLunchesRaised_staysSpreadFromThePurchase() = runTest {
        val viewModel = openCheese()
        viewModel.close()
        viewModel.openToCorrect(addCheeseForAWeekOfLunches())
        testScheduler.runCurrent()

        viewModel.save(grams(420), isTracked = true)

        assertEquals((5..11).map { it to 60 }, portions())
    }

    @Test
    fun save_foodForAWeekOfLunchesAfterLunchHasEnded_countsThatLunchToo() = runTest {
        val viewModel = openCheese()
        viewModel.close()
        viewModel.openToCorrect(addCheeseForAWeekOfLunches())
        testScheduler.runCurrent()

        now = LocalDateTime(2026, 1, 9, 15, 0)
        viewModel.save(grams(200), isTracked = true)

        assertEquals(List(5) { cheese(20) }, loggedEntries().map { it.snapshot })
        assertEquals(listOf(10 to 100, 11 to 100), portions())
    }

    @Test
    fun save_thrownAwayOrWrongCount_changesOnlyTheBatch() = runTest {
        val viewModel = openCheese()

        viewModel.selectReason(CorrectionReason.WrongCount)
        viewModel.save(grams(150), isTracked = true)
        assertEquals(grams(150), left())

        viewModel.openToCorrect(batch()!!.id)
        viewModel.selectReason(CorrectionReason.ThrownAway)
        viewModel.save(grams(0), isTracked = true)
        assertNull(batch())

        assertEquals(
            listOf(StashCorrectionReason.WrongCount, StashCorrectionReason.ThrownAway),
            corrections(),
        )
        assertEquals(emptyList(), loggedEntries())
    }

    @Test
    fun save_higherAmount_storesNoReasonAndLogsNothing() = runTest {
        val viewModel = openCheese()

        viewModel.save(grams(300), isTracked = true)

        assertEquals(grams(300), left())
        assertEquals(listOf(null), corrections())
        assertEquals(emptyList(), loggedEntries())
    }

    @Test
    fun save_tappedTwice_logsTheFoodOnce() = runTest {
        val viewModel = openCheese(addedAt = fridayAt1230)
        eventStore.gate = CompletableDeferred()

        viewModel.save(grams(150), isTracked = true)
        viewModel.save(grams(150), isTracked = true)
        eventStore.gate.complete(Unit)
        testScheduler.runCurrent()

        assertEquals(1, loggedEntries().size)
        assertEquals(grams(150), left())
    }

    @Test
    fun save_screenLeftWhileSaving_stillLogsTheFood() = runTest {
        val viewModel = openCheese(addedAt = fridayAt1230)
        eventStore.gate = CompletableDeferred()

        viewModel.save(grams(150), isTracked = true)
        viewModel.viewModelScope.cancel()
        eventStore.gate.complete(Unit)
        testScheduler.runCurrent()

        assertEquals(1, loggedEntries().size)
        assertEquals(grams(150), left())
    }

    @Test
    fun open_again_forgetsTheChoicesOfTheLastTime() = runTest {
        val viewModel = openCheese()
        viewModel.selectReason(CorrectionReason.ThrownAway)
        viewModel.selectMeal(breakfast.id)
        viewModel.close()
        assertNull(viewModel.uiState.value)

        viewModel.openToCorrect(batch()!!.id)

        val state = assertNotNull(viewModel.uiState.value)
        assertEquals(BatchDialogMode.Correcting(CorrectionReason.Eaten), state.mode)
        assertEquals(lunch, state.selectedMeal)
    }

    @Test
    fun eat_100gFromTheNewerOfTwoBatches_lowersOnlyThatOne() = runTest {
        val viewModel = openCheese()
        viewModel.close()
        val newerId = addNewerCheese()

        viewModel.openToEat(newerId)
        viewModel.eat(cheese(100), isTracked = true)

        val entry = loggedEntries().single()
        assertEquals(cheese(100), entry.snapshot)
        assertEquals(setOf(profile.id), entry.profileIds)
        assertEquals(lunch.id, entry.mealId)
        assertEquals(fridayAt13.instant(), entry.entryTimestamp)
        assertEquals(listOf(grams(200), grams(200)), leftInEach())
    }

    @Test
    fun eat_tappedTwice_logsTheFoodOnce() = runTest {
        val viewModel = openCheese()
        viewModel.openToEat(batch()!!.id)
        eventStore.gate = CompletableDeferred()

        viewModel.eat(cheese(50), isTracked = true)
        viewModel.eat(cheese(50), isTracked = true)
        eventStore.gate.complete(Unit)
        testScheduler.runCurrent()

        assertEquals(1, loggedEntries().size)
        assertEquals(grams(150), left())
    }

    @Test
    fun eat_batchUsedUpWhileSaving_logsTheFoodAndLeavesTheOtherBatchAlone() = runTest {
        val viewModel = openCheese()
        viewModel.close()
        val newerId = addNewerCheese()
        viewModel.openToEat(newerId)
        eventStore.gate = CompletableDeferred()
        backgroundScope.launch {
            stashService.correctAmount(newerId, grams(0), StashCorrectionReason.ThrownAway)
        }
        testScheduler.runCurrent()

        viewModel.eat(cheese(100), isTracked = true)
        eventStore.gate.complete(Unit)

        assertEquals(cheese(100), loggedEntries().single().snapshot)
        assertEquals(listOf(grams(200)), leftInEach())
    }

    @Test
    fun eat_shownRestOfAThird_logsAnUntrackedCopyOfAllOfItAndUsesUpTheBatch() = runTest {
        val viewModel = openCheese(cheesePackages(1.0 / 3))

        viewModel.openToEat(batch()!!.id)
        viewModel.eat(cheesePackages(0.33), isTracked = false)

        val eaten = loggedEntries().single().snapshot
        assertUntrackedCheese(eaten)
        assertEquals(cheesePackages(1.0 / 3).quantity, eaten.quantity)
        assertNull(batch())
    }

    @Test
    fun eat_batchMovedWhileItsDialogIsOpen_takesTheFoodFromItInTheNewStash() = runTest {
        val viewModel = openCheese()
        val workId = StashId()
        stashService.handle(StashListCommand.Create(workId, "Work"))
        viewModel.openToEat(batch()!!.id)

        stashService.moveBatch(batch()!!.id, workId)
        testScheduler.runCurrent()
        viewModel.eat(cheese(50), isTracked = true)

        assertEquals(grams(150), left())
        assertEquals(workId, batch()!!.stashId)
        assertEquals(1, loggedEntries().size)
    }

    @Test
    fun eat_stashDeletedWhileTheDialogIsOpen_closesItAndLogsNothing() = runTest {
        val viewModel = openCheese()
        viewModel.openToEat(batch()!!.id)

        stashService.handle(StashListCommand.Delete(batch()!!.stashId))
        testScheduler.runCurrent()
        assertNull(viewModel.uiState.value)
        viewModel.eat(cheese(50), isTracked = true)

        assertEquals(emptyList(), loggedEntries())
    }

    @Test
    fun save_eatenAndNotTracked_logsAnUntrackedCopyThatStillLowersTheBatch() = runTest {
        val viewModel = openCheese(addedAt = fridayAt1230)

        viewModel.save(grams(150), isTracked = false)

        assertUntrackedCheese(loggedEntries().single().snapshot)
        assertEquals(grams(150), left())
    }

    private fun assertUntrackedCheese(food: MeasuredFoodSnapshot) {
        val id = assertIs<FoodSnapshotId.Anonymous>(food.id)
        assertEquals<FoodSnapshotId?>(cheese(50).id, id.trackedId)
    }

    /** Packages of 500 g. */
    private fun cheesePackages(count: Double) =
        cheese(0)
            .copy(
                quantity = FoodSnapshotQuantity.Package(count, null, 500.grams.toAbsoluteQuantity())
            )

    /** 300 g, added on Tuesday. */
    private suspend fun TestScope.addNewerCheese(): BatchId {
        val tuesday = LocalDateTime(2026, 1, 6, 18, 0)
        stashService.addFoods(listOf(cheese(300)), stashId = null, addedAt = tuesday.instant())
        testScheduler.runCurrent()
        return stashService.observeBatches().first().last().id
    }

    /** 300 g for lunch, added on Monday just after the other one. */
    private suspend fun TestScope.addCheeseForAWeekOfLunches(): BatchId {
        val aWeekOfLunches = ChosenPlan(UsePeriod.Days(7), setOf(lunch.id))
        add(cheese(300), aWeekOfLunches, monday.instant() + 1.minutes)
        testScheduler.runCurrent()
        return stashService.observeBatches().first().last().id
    }

    private suspend fun add(
        food: MeasuredFoodSnapshot,
        choice: ChosenPlan,
        addedAt: Instant,
    ) =
        assumedEatingService.addFoods(
            listOf(Purchase(food, choice, lastChoice = ChosenPlan())),
            stashId = null,
            addedAt = addedAt,
        )

    /** What is assumed of the newest batch on each day of January 2026, in grams. */
    private suspend fun TestScope.portions(): List<Pair<Int, Int>> {
        testScheduler.runCurrent()
        val newest = stashService.observeBatches().first().last().id
        return (1..31).flatMap { day ->
            assumedEatingService
                .observePortions(profile.id, LocalDate(2026, 1, day))
                .first()
                .filter { it.batchId == newest }
                .map { day to it.food.quantity.absoluteQuantity.forceWeight().grams.roundToInt() }
        }
    }

    private suspend fun TestScope.leftInEach(): List<FoodSnapshotQuantity> {
        testScheduler.runCurrent()
        return stashService.observeBatches().first().map { it.amountLeft }
    }

    /** Cheese for one meal, added on Monday and opened on Friday at 13:00. */
    private suspend fun TestScope.openCheese(
        added: MeasuredFoodSnapshot = cheese(200),
        addedAt: LocalDateTime = monday,
    ): BatchDialogViewModel {
        val _ =
            notifier.subscribe(
                backgroundScope,
                StashFoodDiarySynchronizer(stashService, diaryService),
            )
        testScheduler.runCurrent()
        accountService.handle(AccountCommand.AddProfile(profile))
        add(added, ChosenPlan(), addedAt.instant())

        val viewModel =
            BatchDialogViewModel(
                stashService = stashService,
                foodDiaryService = diaryService,
                assumedEatingService = assumedEatingService,
                mealPlanService = mealPlanService,
                appProfileManager = AppProfileManager(accountService, ActiveProfile(profile)),
                now = { now },
            )
        viewModel.openToCorrect(batch()!!.id)
        val _ = viewModel.uiState.first { it != null }
        // Keeps the state up to date as the screen does.
        backgroundScope.launch { viewModel.uiState.collect {} }
        testScheduler.runCurrent()
        return viewModel
    }

    private fun TestScope.loggedEntries(): List<FoodDiaryEntryCreatedEntryEvent> {
        testScheduler.runCurrent()
        return eventStore.stored.filterIsInstance<FoodDiaryEntryCreatedEntryEvent>()
    }

    private fun corrections() =
        eventStore.stored.filterIsInstance<BatchAmountCorrectedEvent>().map { it.reason }

    private suspend fun TestScope.batch(): Batch? {
        testScheduler.runCurrent()
        return stashService.observeBatches().first().singleOrNull()
    }

    private suspend fun TestScope.left() = batch()?.amountLeft

    private fun meal(name: String, from: Int, until: Int) =
        Meal(
            name = name,
            timeWindow = Meal.TimeWindow.Range(LocalTime(from, 0), LocalTime(until, 0)),
        )

    private fun LocalDateTime.instant() = toInstant(TimeZone.currentSystemDefault())

    private fun grams(amount: Int) = FoodSnapshotQuantity.Weight(amount.grams, null, null)

    private fun cheese(amount: Int) =
        MeasuredFoodSnapshot(
            TrackedLeafFoodSnapshot(
                id = FoodSnapshotId.OpenFoodFacts("456"),
                name = FoodName(fallback = "Cheese"),
                brand = null,
                image = null,
                nutritionFacts = NutritionFacts(),
            ),
            grams(amount),
        )
}
