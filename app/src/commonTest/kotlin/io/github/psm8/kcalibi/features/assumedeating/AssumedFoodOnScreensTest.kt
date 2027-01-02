package io.github.psm8.kcalibi.features.assumedeating

import androidx.compose.runtime.mutableStateOf
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.AccountCommand
import com.maksimowiczm.foodyou.account.domain.HomeCard
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.common.di.applicationCoroutineScope
import com.maksimowiczm.foodyou.common.domain.EnergyUnit
import com.maksimowiczm.foodyou.common.domain.Language
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutrientValue.Companion.toNutrientValue
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.sum
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.kilocalories
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.features.home.integration.HomeDao
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryEntity
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryPayload
import com.maksimowiczm.foodyou.features.home.ui.HomeFoodState
import com.maksimowiczm.foodyou.features.home.ui.HomeMealState
import com.maksimowiczm.foodyou.features.home.ui.HomeUiState
import com.maksimowiczm.foodyou.features.home.ui.HomeViewModel
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.application.QuickFoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryMealRepository
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlanCommand
import com.maksimowiczm.foodyou.preferences.domain.HomeCardsOrderPreference
import com.maksimowiczm.foodyou.preferences.domain.UserPreferences
import com.maksimowiczm.foodyou.preferences.domain.UserPreferencesRepository
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.ChosenPlan
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import io.github.psm8.kcalibi.dailygoal.DailyGoalService
import io.github.psm8.kcalibi.features.dailygoal.GoalCardUiState
import io.github.psm8.kcalibi.features.dailygoal.goalCard
import io.github.psm8.kcalibi.features.photologging.FakeCredentialsRepository
import io.github.psm8.kcalibi.features.photologging.InMemoryPreferences
import io.github.psm8.kcalibi.features.shopreceipts.receiptFoodFakes
import io.github.psm8.kcalibi.features.stash.ActiveProfile
import io.github.psm8.kcalibi.features.stash.AddToStashViewModel
import io.github.psm8.kcalibi.features.stash.FakeBatchRepository
import io.github.psm8.kcalibi.features.stash.FakeEventStore
import io.github.psm8.kcalibi.features.stash.NoReferences
import io.github.psm8.kcalibi.features.stash.StashListViewModel
import io.github.psm8.kcalibi.features.stash.addFoods
import io.github.psm8.kcalibi.kcalibiModule
import io.github.psm8.kcalibi.shopreceipts.Barcode
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnectionRepository
import io.github.psm8.kcalibi.shopreceipts.DecidedLine
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import io.github.psm8.kcalibi.shopreceipts.ReceiptDownloadedEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.ReceiptLinesDecidedEvent
import io.github.psm8.kcalibi.shopreceipts.Shop
import io.github.psm8.kcalibi.shopreceipts.ShopProblem
import io.github.psm8.kcalibi.shopreceipts.ShopProduct
import io.github.psm8.kcalibi.stash.application.StashService
import io.github.psm8.kcalibi.stash.domain.BatchId
import io.github.psm8.kcalibi.stash.domain.StashCorrectionReason
import io.github.psm8.kcalibi.stash.domain.StashId
import io.github.psm8.kcalibi.stash.domain.StashListCommand
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.koin.dsl.koinApplication
import org.koin.dsl.module

class AssumedFoodOnScreensTest {
    private val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
    private val first = profile("First")
    private val second = profile("Second")

    private var clock: Clock = Clock.System
    private val eventStore = FakeEventStore()
    private val notifier = InMemoryEventNotifier()
    private val homeDao = FakeHomeDao()
    private val stashService = StashService(eventStore, notifier, FakeBatchRepository())
    private val mealPlanService = MealPlanService(eventStore, notifier)
    private val accountService = AccountService(eventStore, notifier)
    private val assumedEatingService =
        AssumedEatingService(
            eventStore,
            notifier,
            stashService,
            mealPlanService,
            accountService,
            FoodDiaryService(eventStore, notifier, NoReferences, NoReferences),
        )

    private val dailyGoalService = DailyGoalService(eventStore, notifier)
    private val preferences = InMemoryPreferences()
    private val koin =
        koinApplication(createEagerInstances = false) {
                modules(
                    kcalibiModule,
                    receiptFoodFakes(eventStore),
                    module {
                        single<Clock> { Clock.System }
                        applicationCoroutineScope { CoroutineScope(Job()) }
                    },
                )
            }
            .koin

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() {
        koin.close()
        Dispatchers.resetMain()
    }

    @Test
    fun home_saladAdded_countsInTheMealNextToLoggedFood() = runScreenTest {
        homeDao.entries.value = listOf(loggedToday(first, salad(50)))

        AddToStashViewModel(stashService, assumedEatingService)
            .add(Purchase(salad(300), lastChoice = ChosenPlan()), stashId = null, BatchId())

        val meal = mealOnHome(first)
        assertEquals(
            listOf(salad(300)),
            meal.foods.filterIsInstance<HomeFoodState.Assumed>().map { it.portion.food },
        )
        assertEquals(350.0, meal.kilocalories)
    }

    @Test
    fun home_allAssumedFoodSkipped_leavesLoggedFoodUntilItIsUndone() = runScreenTest {
        homeDao.entries.value = listOf(loggedToday(first, salad(50)))
        addAssumed(salad(300))
        addAssumed(salad(200))
        val portions =
            mealOnHome(first).foods.filterIsInstance<HomeFoodState.Assumed>().map { it.portion }
        val viewModel = SkipViewModel(assumedEatingService)

        viewModel.skip(portions)
        val skipped = viewModel.skippedUiEvent.first()
        assertEquals(50.0, mealOnHome(first).kilocalories)

        viewModel.undoSkip(skipped)
        assertEquals(550.0, mealOnHome(first).kilocalories)
    }

    @Test
    fun home_ofTheSecondProfile_showsOnlyItsLoggedFood() = runScreenTest {
        homeDao.entries.value = listOf(loggedToday(second, salad(50)))

        addAssumed(salad(300))

        assertEquals(50.0, mealOnHome(second).kilocalories)
    }

    @Test
    fun currentMeal_lunchNotEaten_keepsLoggedFoodAndMovesAssumedFoodToDinner() = runScreenTest {
        val lunch = meal("Lunch", from = 12, until = 14)
        val dinner = meal("Dinner", from = 18, until = 20)
        mealPlanService.handle(MealPlanCommand.UpdateMeals(listOf(lunch, dinner)))
        clock = clockAt("2026-01-10T13:00")
        homeDao.entries.value = listOf(loggedToday(first, salad(50)).copy(mealId = lunch.id.value))
        addAssumed(salad(300))
        addAssumed(salad(200))
        val viewModel = SkipViewModel(assumedEatingService)

        val before = home(first)
        val current = checkNotNull(before.currentMeal)
        assertEquals(550.0, current.kilocalories)
        assertEquals(before.meals.first(), current)

        val portions = current.foods.filterIsInstance<HomeFoodState.Assumed>().map { it.portion }
        viewModel.skip(portions.take(1))
        assertEquals(250.0, home(first).currentMeal?.kilocalories)

        viewModel.skip(portions)
        val skipped = home(first)
        assertEquals(50.0, skipped.currentMeal?.kilocalories)
        assertEquals(500.0, skipped.meals.last().kilocalories)

        viewModel.undoSkip(portions)
        assertEquals(before.currentMeal, home(first).currentMeal)
    }

    @Test
    fun currentMeal_whileYesterdayIsSelected_isTheOneOfToday() = runScreenTest {
        val today = loggedToday(first, salad(100))
        val yesterday = today.date.minus(1, DateTimeUnit.DAY)
        homeDao.entries.value = listOf(today, loggedToday(first, salad(500)).copy(date = yesterday))
        addAssumed(salad(300))

        val home = home(first, yesterday)

        assertEquals(400.0, home.currentMeal?.kilocalories)
        assertEquals(500.0, home.meals.single().kilocalories)
    }

    @Test
    fun goalCard_1200LoggedAnd1300AssumedWithAGoalOf2000_shows2500With1300Assumed() =
        runScreenTest {
            dailyGoalService.setGoal(first.id, 2000.kilocalories, Clock.System.now())
            homeDao.entries.value = listOf(loggedToday(first, salad(1200)))
            addAssumed(salad(1300))

            val card = home(first).goalCard()

            assertEquals(
                GoalCardUiState(total = 2500, assumed = 1300, goal = 2000, hasGoalToday = true),
                card,
            )
            assertEquals(-500, card.left)
        }

    @Test
    fun homeDiaryAndGoalCard_showTheSameTotal() = runScreenTest {
        homeDao.entries.value =
            listOf(
                loggedToday(first, salad(1000)),
                loggedToday(first, salad(200)).copy(mealId = null),
                loggedToday(second, salad(70)),
            )
        addAssumed(salad(1300))

        val home = home(first)
        val diary = DayFoodQuery(homeDao, assumedEatingService).observe(first.id, home.date).first()

        val logged = diary.logged.map { it.payload as HomeEntryPayload.FoodDiaryEntry }
        val diaryFoods = logged.map { it.snapshot } + diary.assumed.map { it.food }
        assertEquals(
            2500.0,
            diaryFoods.map { it.measuredNutritionFacts }.sum().energy.value?.kilocalories,
        )
        assertEquals(listOf(2300.0, 200.0), home.meals.map { it.kilocalories })
        assertEquals(2500, home.goalCard().total)
    }

    @Test
    fun goalCard_ofAnEarlierDay_showsThatDayWithTheGoalItHad() = runScreenTest {
        val now = Clock.System.now()
        val today = loggedToday(first, salad(100))
        val yesterday = today.date.minus(1, DateTimeUnit.DAY)
        dailyGoalService.setGoal(first.id, 2200.kilocalories, now - 1.days)
        dailyGoalService.setGoal(first.id, 2000.kilocalories, now)
        homeDao.entries.value = listOf(today, loggedToday(first, salad(500)).copy(date = yesterday))

        fun card(total: Int, goal: Int?) =
            GoalCardUiState(total, assumed = 0, goal, hasGoalToday = true)
        assertEquals(card(100, 2000), home(first).goalCard())
        assertEquals(card(500, 2200), home(first, yesterday).goalCard())
        assertEquals(
            card(0, null),
            home(first, yesterday.minus(1, DateTimeUnit.DAY)).goalCard(),
        )
    }

    @Test
    fun goalCard_ofTheSecondProfile_hasItsOwnGoal() = runScreenTest {
        dailyGoalService.setGoal(first.id, 2000.kilocalories, Clock.System.now())
        dailyGoalService.setGoal(second.id, 1800.kilocalories, Clock.System.now())

        assertEquals(1800, home(second).goalCard().goal)
    }

    @Test
    fun purchaseOf1500Kcal_asksHowLongItLastsOnlyAboveTheGoalOfTheFirstProfile() = runScreenTest {
        val now = Clock.System.now()
        assertTrue(purchaseUsePlan().isCompleteFor(salad(1500)))

        dailyGoalService.setGoal(second.id, 1000.kilocalories, now)
        assertTrue(purchaseUsePlan().isCompleteFor(salad(1500)))

        dailyGoalService.setGoal(first.id, 1200.kilocalories, now)
        assertFalse(purchaseUsePlan().isCompleteFor(salad(1500)))
    }

    @Test
    fun bigPurchaseAddedWithoutTheUser_isAskedAboutUntilTheySayHowLongItLasts() = runScreenTest {
        dailyGoalService.setGoal(first.id, 1200.kilocalories, Clock.System.now())
        addAssumed(salad(1500))
        val query = unchosenUsePeriodsQuery()
        val batch = stashService.observeBatches().first().single()
        assertEquals(setOf(batch.id), query.observe().first().keys)

        assumedEatingService.changeUsePlan(
            batch.id,
            ChosenPlan(period = UsePeriod.Days(3)),
            clock.now(),
        )
        assertEquals(emptySet(), query.observe().first().keys)

        // The corrected food has no choice of its own, but the batch keeps its use plan.
        val (public, quantity) = salad(1500)
        val own = (public as TrackedLeafFoodSnapshot).copy(id = FoodSnapshotId.OpenFoodFacts("9"))
        stashService.replaceFood(batch.id, MeasuredFoodSnapshot(own, quantity)) { emptyList() }
        assertEquals(own.id, stashService.observeBatches().first().single().snapshot.id)
        assertEquals(emptySet(), query.observe().first().keys)
    }

    @Test
    fun bigPurchaseOfFoodWithARememberedUsePeriod_isNotAskedAbout() = runScreenTest {
        addAssumed(salad(1500))
        addAssumed(salad(1500))
        dailyGoalService.setGoal(first.id, 1200.kilocalories, Clock.System.now())
        val newest = stashService.observeBatches().first().last()

        val threeDays = ChosenPlan(period = UsePeriod.Days(3))
        assumedEatingService.changeUsePlan(newest.id, threeDays, clock.now())

        assertEquals(emptySet(), unchosenUsePeriodsQuery().observe().first().keys)
    }

    @Test
    fun useOfABigPurchase_isAskedAboutForTheAmountThatIsInTheBatch() = runScreenTest {
        dailyGoalService.setGoal(first.id, 1200.kilocalories, Clock.System.now())
        addAssumed(salad(40))
        val id = stashService.observeBatches().first().single().id

        stashService.replaceFood(id, salad(4000)) { emptyList() }
        assertEquals(setOf(id), unchosenUsePeriodsQuery().observe().first().keys)

        stashService.correctAmount(id, salad(50).quantity, StashCorrectionReason.WrongCount)
        assertEquals(emptySet(), unchosenUsePeriodsQuery().observe().first().keys)
    }

    @Test
    fun home_saysHowManyReceiptLinesAreNotCounted() = runScreenTest {
        val receipt =
            ReceiptDownloadedEvent(
                ReceiptId(Shop.Biedronka, "1"),
                """{"date": "2026-01-10T17:00:00", "total_price": 5.0, "items": [
                    {"name": "Rolls", "ean": "1234567", "quantity": 1,
                    "total_price_without_discount": 5.0},
                    {"name": "Bread", "quantity": 1, "total_price_without_discount": 5.0}]}""",
                connectedAt = Instant.parse("2026-01-01T00:00:00Z"),
            )
        eventStore.publishAll(mapOf("ShopReceipts" to listOf(receipt)))

        val viewModel = homeViewModel(first)
        val lines =
            withContext(Dispatchers.Default) {
                withTimeoutOrNull(5.seconds) {
                    viewModel.uiState.first { it.unmatchedLines > 0 }.unmatchedLines
                }
            }
        viewModel.close()

        assertEquals(2, lines)
    }

    @Test
    fun stashList_showsFoodInItsOwnStash() = runScreenTest {
        val work = StashId()
        addAssumed(salad(300))
        stashService.handle(StashListCommand.Create(work, "Work"))
        addAssumed(salad(500), work)

        val stashes =
            StashListViewModel(stashService, assumedEatingService).stashes.first { it != null }!!

        val (atHome, atWork) = stashService.observeBatches().first()
        assertEquals(
            listOf(listOf(atHome), listOf(atWork)),
            stashes.map { it.batches },
        )
    }

    @Test
    fun home_whileTheClockTicks_readsTheDaysFoodOnce() = runScreenTest {
        val viewModel = homeViewModel(first)
        backgroundScope.launch { viewModel.uiState.collect {} }

        advanceTimeBy(10.minutes)

        assertEquals(1, homeDao.reads)
        viewModel.close()
    }

    @Test
    fun home_shopLoginExpired_saysSoAndStillShowsTheMeals() = runScreenTest {
        assertEquals(null, home(first).shopProblem)
        val _ = preferences.edit {
            it[byteArrayPreferencesKey("biedronka:accessToken")] = byteArrayOf(1)
            it[byteArrayPreferencesKey("biedronka:refreshToken")] = byteArrayOf(2)
            it[stringPreferencesKey("biedronka:problem")] = "LoginExpired"
        }

        val home = home(first)

        assertEquals(ShopProblem.LoginExpired, home.shopProblem)
        assertEquals(listOf(snacks.name), home.meals.map { (it as HomeMealState.Linked).name })
    }

    @Test
    fun home_receiptAddedFoodToday_showsItUntilTomorrow() = runScreenTest {
        assertEquals(emptyList(), home(first).addedFromReceipts)
        val decided =
            ReceiptLinesDecidedEvent(
                ReceiptId(Shop.Biedronka, "1"),
                listOf(
                    DecidedLine(
                        0,
                        ShopProduct.Public(Barcode("1")),
                        LineOutcome.Added(BatchId(), salad(300)),
                    ),
                    DecidedLine(1, ShopProduct.Public(Barcode("2")), LineOutcome.NoFood),
                ),
                decidedAt = clock.now(),
            )
        eventStore.publishAll(mapOf("ShopReceiptFood" to listOf(decided)))

        var now = decided.decidedAt
        clock =
            object : Clock {
                override fun now() = now
            }
        val viewModel = homeViewModel(first)
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        assertEquals(listOf(salad(300)), viewModel.uiState.value.addedFromReceipts)

        now += 1.days
        advanceTimeBy(2.minutes)
        assertEquals(emptyList(), viewModel.uiState.value.addedFromReceipts)
        viewModel.close()
    }

    @Test
    fun home_countsUnconfirmedReceiptsNotTheirLines() = runScreenTest {
        for (number in listOf("1", "2")) {
            val unconfirmed = LineOutcome.Unconfirmed(salad(300))
            val lines =
                listOf(
                    DecidedLine(0, ShopProduct.Public(Barcode("1")), unconfirmed),
                    DecidedLine(1, ShopProduct.Public(Barcode("2")), unconfirmed),
                )
            val decided =
                ReceiptLinesDecidedEvent(ReceiptId(Shop.Biedronka, number), lines, clock.now())
            eventStore.publishAll(mapOf("ShopReceiptFood" to listOf(decided)))
        }

        val home = home(first)

        assertEquals(2, home.unconfirmedReceipts)
        assertEquals(emptyList(), home.addedFromReceipts)
    }

    private suspend fun addAssumed(food: MeasuredFoodSnapshot, stashId: StashId? = null) =
        assumedEatingService.addFoods(
            listOf(Purchase(food, lastChoice = ChosenPlan())),
            stashId,
            clock.now(),
        )

    private fun runScreenTest(block: suspend TestScope.() -> Unit) = runTest {
        mealPlanService.handle(MealPlanCommand.Initialize(Language.English, listOf(snacks)))
        accountService.handle(AccountCommand.AddProfile(first))
        accountService.handle(AccountCommand.AddProfile(second))
        block()
    }

    private fun homeViewModel(profile: Profile) =
        HomeViewModel(
            mealPlanService = mealPlanService,
            appProfileManager = AppProfileManager(accountService, ActiveProfile(profile)),
            dayFoodQuery = DayFoodQuery(homeDao, assumedEatingService),
            dailyGoalService = dailyGoalService,
            accountService = accountService,
            foodDiaryService = FoodDiaryService(eventStore, notifier, NoReferences, NoReferences),
            quickFoodDiaryService = QuickFoodDiaryService(eventStore, notifier, NoQuickReferences),
            stashService = stashService,
            preferencesRepository = DefaultCardsOrder,
            photoServerCredentialsRepository = FakeCredentialsRepository(),
            biedronkaConnectionRepository = BiedronkaConnectionRepository(preferences),
            receiptFoodService = koin.get(),
            clock = clock,
        )

    /** Ends before the main dispatcher is gone, which the reading of the receipts returns to. */
    private suspend fun HomeViewModel.close() = viewModelScope.coroutineContext.job.cancelAndJoin()

    private suspend fun home(profile: Profile, date: LocalDate? = null): HomeUiState {
        val viewModel = homeViewModel(profile)
        if (date != null) viewModel.selectDate(date)
        val state = viewModel.uiState.first { it.meals.isNotEmpty() }
        // Its clock would keep the test running.
        viewModel.close()
        return state
    }

    private fun HomeUiState.goalCard() = goalCard(EnergyUnit.Kilocalories, Clock.System.now())

    private suspend fun mealOnHome(profile: Profile): HomeMealState = home(profile).meals.single()

    /** For food bought for the first time, before the user chooses anything. */
    private suspend fun purchaseUsePlan(): PurchaseUsePlan {
        val viewModel =
            UsePlanViewModel(
                assumedEatingService,
                mealPlanService,
                accountService,
                dailyGoalService,
            )
        val state = viewModel.uiState.filterNotNull().first()
        return PurchaseUsePlan(
            ChosenPlan(),
            state,
            mutableStateOf(UsePlanForm()),
            ingredients = null,
        )
    }

    private val HomeMealState.kilocalories: Double?
        get() = foods.map { it.measuredNutritionFacts }.sum().energy.value?.kilocalories

    private fun loggedToday(profile: Profile, food: MeasuredFoodSnapshot) =
        HomeEntryEntity(
            entryId = Uuid.random(),
            profileId = profile.id.value,
            mealId = snacks.id.value,
            date = clock.now().toLocalDateTime(TimeZone.currentSystemDefault()).date,
            time = LocalTime(12, 0),
            payload = HomeEntryPayload.FoodDiaryEntry(food),
        )

    private fun unchosenUsePeriodsQuery() =
        UnchosenUsePeriodsQuery(
            stashService,
            assumedEatingService,
            accountService,
            dailyGoalService,
            clock,
        )

    /** One kilocalorie per gram. */
    private fun salad(grams: Int) =
        MeasuredFoodSnapshot(
            TrackedLeafFoodSnapshot(
                id = FoodSnapshotId.OpenFoodFacts("123"),
                name = FoodName(fallback = "Salad"),
                brand = null,
                image = null,
                nutritionFacts = NutritionFacts(energy = 100.kilocalories.toNutrientValue()),
            ),
            FoodSnapshotQuantity.Weight(grams.grams, null, null),
        )

    private fun meal(name: String, from: Int, until: Int) =
        Meal(
            name = name,
            timeWindow = Meal.TimeWindow.Range(LocalTime(from, 0), LocalTime(until, 0)),
        )

    private fun clockAt(time: String) =
        object : Clock {
            override fun now() =
                LocalDateTime.parse(time).toInstant(TimeZone.currentSystemDefault())
        }

    private fun profile(name: String) =
        Profile(
            name = name,
            avatar = Profile.Avatar.Predefined(Profile.Avatar.Predefined.Variant.Man),
        )
}

private object DefaultCardsOrder : UserPreferencesRepository {
    override fun observe(key: String): Flow<UserPreferences> =
        flowOf(HomeCardsOrderPreference(HomeCard.defaultOrder))

    override suspend fun update(key: String, transform: (UserPreferences) -> UserPreferences) =
        error("Not used")
}

private object NoQuickReferences : QuickFoodDiaryEntryMealRepository {
    override suspend fun findEntriesUsing(mealId: MealId) = emptyList<QuickFoodDiaryEntryId>()

    override suspend fun saveReference(diaryEntryId: QuickFoodDiaryEntryId, mealId: MealId) = Unit

    override suspend fun removeReference(entryId: QuickFoodDiaryEntryId) = Unit
}

/** Holds [entries]. Nothing is written through it here. */
private class FakeHomeDao : HomeDao() {
    val entries = MutableStateFlow(emptyList<HomeEntryEntity>())

    var reads = 0

    override fun observeEntries(profileId: Uuid, date: LocalDate): Flow<List<HomeEntryEntity>> {
        reads++
        return entries.map { entries ->
            entries.filter { it.profileId == profileId && it.date == date }
        }
    }

    override suspend fun loadLatest(profileId: Uuid, limit: Int) = error("Not used")

    override suspend fun insertAll(entities: List<HomeEntryEntity>) = error("Not used")

    override suspend fun findAllById(entryId: Uuid) = error("Not used")

    override suspend fun updateAll(entities: List<HomeEntryEntity>) = error("Not used")

    override suspend fun delete(entryId: Uuid) = error("Not used")

    override suspend fun updateTimestamp(entryId: Uuid, date: LocalDate, time: LocalTime) =
        error("Not used")

    override suspend fun updateMealId(entryId: Uuid, mealId: Uuid?) = error("Not used")

    override suspend fun clearMealId(entryId: Uuid) = error("Not used")
}
