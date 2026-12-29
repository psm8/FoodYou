package io.github.psm8.kcalibi.features.leftovercheck

import androidx.lifecycle.SavedStateHandle
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.AccountCommand
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.capabilities.foodtoadd.toPurchase
import com.maksimowiczm.foodyou.common.domain.Language
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedCompositeFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.features.diary.NoReferences
import com.maksimowiczm.foodyou.features.stash.FakeBatchRepository
import com.maksimowiczm.foodyou.features.stash.FakeEventStore
import com.maksimowiczm.foodyou.features.stash.addFoods
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCreatedEntryEvent
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealPlanCommand
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.ChosenPlan
import io.github.psm8.kcalibi.assumedeating.EatingHabits
import io.github.psm8.kcalibi.assumedeating.FoodLeft
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate

class LeftoverCheckViewModelTest {
    private val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
    private val home = StashId()
    private val work = StashId()
    private val monday = Instant.parse("2026-01-05T12:00:00Z")

    private val eventStore = FakeEventStore()
    private val batches = FakeBatchRepository()
    private var app = App()

    /** The services of one run of the app. What is stored outlives them. */
    private inner class App {
        val notifier = InMemoryEventNotifier()
        val stashService = StashService(eventStore, notifier, batches)
        val mealPlanService = MealPlanService(eventStore, notifier)
        val accountService = AccountService(eventStore, notifier)
        val assumedEatingService =
            AssumedEatingService(
                eventStore,
                notifier,
                stashService,
                mealPlanService,
                accountService,
                FoodDiaryService(eventStore, notifier, NoReferences, NoReferences),
            )
    }

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun foods_assumedOnesFirstAndBatchesOfOneFoodTogether() = runCheckTest {
        app.stashService.addFoods(listOf(food("Rice", 100)), home, monday)
        app.stashService.addFoods(listOf(food("Rice", 50)), work, monday)
        add(food("Ham", 200))
        add(food("Cheese", 300))
        add(food("Ham", 300))

        val state = viewModel().uiState.first { it != null }!!

        assertEquals(home, state.stashId)
        assertEquals(
            listOf(food("Ham", 500), food("Cheese", 300), food("Rice", 100)),
            state.foods.map { it.expected },
        )
        assertEquals(listOf(true, true, false), state.foods.map { it.isAssumed })
    }

    @Test
    fun save_300gOfHamAsNewNextToACheck_adds300gAndLogsOnlyTheCheckedFood() = runCheckTest {
        add(food("Ham", 100))
        add(food("Cheese", 300))
        add(food("Rice", 1000))
        val viewModel = viewModel()
        val week = ChosenPlan(UsePeriod.Days(7), emptySet())

        viewModel.answerNew(
            viewModel.row("Ham"),
            Purchase(food("Ham", 300), ChosenPlan(), lastChoice = week),
        )
        viewModel.answerAmount(viewModel.row("Cheese"), grams(100), isThrownAway = false)
        assertEquals(2, viewModel.uiState.first { it?.checkedCount == 2 }!!.checkedCount)
        viewModel.save(isTracked = true)
        viewModel.savedUiEvent.first()

        assertEquals(
            listOf("Ham" to 100, "Cheese" to 100, "Rice" to 1000, "Ham" to 300),
            left(),
        )
        assertEquals(listOf(food("Cheese", 100), food("Cheese", 100)), logged())
        val newest = app.stashService.observeBatches().first().last().id
        assertEquals(
            LocalDate(2026, 1, 13),
            app.assumedEatingService.observeUsePlans().first().getValue(newest).lastDay,
        )
    }

    @Test
    fun save_newStewNextToTheRestOfItsPasta_logsNoPasta() = runCheckTest {
        val viewModel = viewModelWithNewStew()

        viewModel.answerAmount(viewModel.row("Pasta"), grams(500), isThrownAway = false)
        viewModel.save(isTracked = true)
        viewModel.savedUiEvent.first()

        assertEquals(emptyList(), logged())
        assertEquals(listOf(grams(500), grams(100), grams(800)), amountsLeft())
    }

    @Test
    fun save_allPastaTypedNextToANewStew_leavesAllPasta() = runCheckTest {
        val viewModel = viewModelWithNewStew()

        viewModel.answerAmount(viewModel.row("Pasta"), grams(1000), isThrownAway = false)
        viewModel.save(isTracked = true)
        viewModel.savedUiEvent.first()

        assertEquals(listOf(grams(1000), grams(100), grams(800)), amountsLeft())
    }

    @Test
    fun pastaConfirmedAsShownNextToANewStew_isWhatTheStewLeavesUntilItIsGone() = runCheckTest {
        val viewModel = viewModelWithNewStew()
        assertEquals(food("Pasta", 500), viewModel.row("Pasta").expected)

        viewModel.answerAmount(viewModel.row("Pasta"), grams(500), isThrownAway = false)
        viewModel.clearAnswer(viewModel.stew().id)
        assertEquals(food("Pasta", 1000), viewModel.row("Pasta").expected)
        viewModel.save(isTracked = true)
        viewModel.savedUiEvent.first()

        assertEquals(emptyList(), logged())
        assertEquals(listOf(grams(1000), grams(100)), amountsLeft())
    }

    @Test
    fun pasta_stewDeclinesItsIngredients_isShownInFullAgain() = runCheckTest {
        val viewModel = viewModelWithNewStew()
        val stew = (viewModel.stew().answer as CheckAnswer.New).food.toPurchase()

        viewModel.answerNew(viewModel.stew(), stew.copy(takesIngredients = false))

        assertEquals(food("Pasta", 1000), viewModel.row("Pasta").expected)
    }

    @Test
    fun answerNew_changed_keepsItsPlaceAmongTheDishes() = runCheckTest {
        val viewModel = viewModelWithNewStew()
        val stew = viewModel.stew()
        val new = (stew.answer as CheckAnswer.New).food
        val pasta = viewModel.row("Pasta")
        assertEquals(listOf(new.snapshot), pasta.cookedBefore)
        assertEquals(emptyList(), stew.cookedBefore)
        viewModel.answerAmount(pasta, grams(500), isThrownAway = false)

        viewModel.answerNew(stew, new.toPurchase())

        assertEquals(listOf(new.snapshot), viewModel.row("Pasta").cookedBefore)
        assertEquals(new, (viewModel.stew().answer as CheckAnswer.New).food)
    }

    /** 1000 g of pasta, and a new stew that takes 500 g of it. */
    private suspend fun viewModelWithNewStew(): LeftoverCheckViewModel {
        val stew =
            MeasuredFoodSnapshot(
                TrackedCompositeFoodSnapshot(
                    id = FoodSnapshotId.UserRecipe(Uuid.random()),
                    name = FoodName(fallback = "Stew"),
                    brand = null,
                    image = null,
                    components = listOf(food("Pasta", 500), food("Water", 300)),
                ),
                grams(800),
            )
        add(food("Pasta", 1000))
        add(stew.copy(quantity = grams(100)))
        val viewModel = viewModel()
        viewModel.answerNew(
            viewModel.stew(),
            Purchase(stew, ChosenPlan(), ChosenPlan(), takesIngredients = true),
        )
        return viewModel
    }

    private suspend fun LeftoverCheckViewModel.stew() =
        uiState
            .first { it != null }!!
            .foods
            .single {
                it.expected.id is FoodSnapshotId.UserRecipe
            }

    private suspend fun amountsLeft() =
        app.stashService.observeBatches().first().map { it.amountLeft }

    @Test
    fun save_tappedTwice_savesOnce() = runCheckTest {
        val viewModel = viewModelWithHamAsNewAndCheeseChecked()
        eventStore.gate = CompletableDeferred()

        repeat(2) { viewModel.save(isTracked = true) }
        eventStore.gate.complete(Unit)
        viewModel.savedUiEvent.first()

        assertSavedOnce()
    }

    @Test
    fun save_listRestoredAlthoughItWasSaved_changesNothingAgain() = runCheckTest {
        val savedState = SavedStateHandle()
        val first = viewModelWithHamAsNewAndCheeseChecked(savedState)
        val beforeSaving = savedState.keys().associateWith { savedState.get<Any>(it) }
        first.save(isTracked = true)
        first.savedUiEvent.first()

        val restored = viewModel(SavedStateHandle(beforeSaving))
        restored.save(isTracked = true)
        restored.savedUiEvent.first()

        assertSavedOnce()
    }

    @Test
    fun save_foodAnsweredAsNewInAListThatWasSavedBefore_addsOnlyThatFood() = runCheckTest {
        val savedState = SavedStateHandle()
        val first = viewModelWithHamAsNewAndCheeseChecked(savedState)
        val beforeSaving = savedState.keys().associateWith { savedState.get<Any>(it) }
        first.save(isTracked = true)
        first.savedUiEvent.first()

        val restored = viewModel(SavedStateHandle(beforeSaving))
        restored.answerNew(
            restored.row("Cheese"),
            Purchase(food("Cheese", 200), ChosenPlan(), ChosenPlan()),
        )
        restored.save(isTracked = true)
        restored.savedUiEvent.first()

        assertEquals(
            listOf("Ham" to 100, "Cheese" to 100, "Ham" to 300, "Cheese" to 200),
            left(),
        )
    }

    @Test
    fun answerAmount_shownRestOfAThird_countsAsNothingEaten() = runCheckTest {
        fun packages(count: Double) =
            FoodSnapshotQuantity.Package(count, null, 500.grams.toAbsoluteQuantity())
        add(food("Ham", 0).copy(quantity = packages(1.0 / 3)))
        val viewModel = viewModel()

        viewModel.answerAmount(viewModel.row("Ham"), packages(0.33), isThrownAway = false)

        assertEquals(
            CheckAnswer.Left(FoodLeft.Everything, isThrownAway = false),
            viewModel.row("Ham").answer,
        )
    }

    @Test
    fun clearAnswer_leavesTheFoodUnchecked() = runCheckTest {
        val viewModel = viewModelWithHamAsNewAndCheeseChecked()

        viewModel.clearAnswer(viewModel.row("Cheese").id)
        viewModel.save(isTracked = true)
        viewModel.savedUiEvent.first()

        assertEquals(emptyList(), logged())
        assertEquals(listOf("Ham" to 100, "Cheese" to 300, "Ham" to 300), left())
    }

    private suspend fun viewModelWithHamAsNewAndCheeseChecked(
        savedState: SavedStateHandle = SavedStateHandle()
    ): LeftoverCheckViewModel {
        add(food("Ham", 100))
        add(food("Cheese", 300))
        val viewModel = viewModel(savedState)
        val ham = viewModel.row("Ham")
        val lastChoice = viewModel.lastChoice(ham, EatingHabits())
        viewModel.answerNew(ham, Purchase(food("Ham", 300), ChosenPlan(), lastChoice))
        viewModel.answerAmount(viewModel.row("Cheese"), grams(100), isThrownAway = false)
        return viewModel
    }

    private suspend fun assertSavedOnce() {
        assertEquals(listOf("Ham" to 100, "Cheese" to 100, "Ham" to 300), left())
        assertEquals(listOf(food("Cheese", 100), food("Cheese", 100)), logged())
    }

    private suspend fun LeftoverCheckViewModel.row(name: String) =
        uiState.first { it != null }!!.foods.single { it.expected.id == food(name, 0).id }

    /** Opened on Wednesday, two days after the food was bought. */
    private fun viewModel(savedState: SavedStateHandle = SavedStateHandle()) =
        LeftoverCheckViewModel(
            app.stashService,
            app.assumedEatingService,
            savedState,
            now = { monday + 2.days },
        )

    private suspend fun add(food: MeasuredFoodSnapshot) =
        app.assumedEatingService.addFoods(
            listOf(Purchase(food, ChosenPlan(), ChosenPlan())),
            home,
            monday,
        )

    private suspend fun left() =
        app.stashService.observeBatches().first().map {
            val grams = it.amountLeft as FoodSnapshotQuantity.Weight
            (it.snapshot.id as FoodSnapshotId.OpenFoodFacts).barcode to
                grams.absoluteWeight.grams.toInt()
        }

    private fun logged() =
        eventStore.stored.filterIsInstance<FoodDiaryEntryCreatedEntryEvent>().map { it.snapshot }

    private fun runCheckTest(block: suspend TestScope.() -> Unit) = runTest {
        app.mealPlanService.handle(MealPlanCommand.Initialize(Language.English, listOf(snacks)))
        val avatar = Profile.Avatar.Predefined(Profile.Avatar.Predefined.Variant.Man)
        app.accountService.handle(AccountCommand.AddProfile(Profile(name = "Me", avatar = avatar)))
        app.stashService.handle(StashListCommand.Create(home, "Home"))
        app.stashService.handle(StashListCommand.Create(work, "Work"))
        block()
    }

    private fun grams(amount: Int) = FoodSnapshotQuantity.Weight(amount.grams, null, null)

    private fun food(name: String, grams: Int) =
        MeasuredFoodSnapshot(
            TrackedLeafFoodSnapshot(
                id = FoodSnapshotId.OpenFoodFacts(name),
                name = FoodName(fallback = name),
                brand = null,
                image = null,
                nutritionFacts = NutritionFacts(),
            ),
            grams(grams),
        )
}
