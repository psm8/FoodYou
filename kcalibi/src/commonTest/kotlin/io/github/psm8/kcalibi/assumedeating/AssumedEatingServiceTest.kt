package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.DeleteStrategy
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlanCommand
import com.maksimowiczm.foodyou.stash.domain.BatchAddedEvent
import com.maksimowiczm.foodyou.stash.domain.StashCreatedEvent
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import com.maksimowiczm.foodyou.userproduct.domain.UserProductDeletedEvent
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeDeletedEvent
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class AssumedEatingServiceTest {
    private val monday = LocalDate(2026, 1, 5)
    private val mondayAt17 =
        LocalDateTime(2026, 1, 5, 17, 0).toInstant(TimeZone.currentSystemDefault())
    private val lunch = meal("Lunch", from = 12, until = 14)
    private val dinner = meal("Dinner", from = 16, until = 19)
    private val breakfast = meal("Breakfast", from = 7, until = 9)

    private val fixture = EatingFixture(breakfast, lunch, dinner)
    private val first = fixture.first
    private val second = fixture.second
    private val eventStore = fixture.eventStore
    private val stashService = fixture.stashService
    private val service = fixture.service

    private val pancakes = food("Pancakes", servings(10.0))
    private val pasta = food("Pasta", grams(1000.0))

    private val rice = food("Rice", grams(3000.0))
    private val threeMonths = UseChoice(UsePeriod.Months(3), emptySet())

    @Test
    fun severalFoodsAddedAtOnce_areAllAssumedForTheMealOfThatTime() = runEatingTest {
        val dish = recipe(grams(900.0), food("Rice", grams(300.0)))

        fixture.add(pancakes, pasta, dish, addedAt = mondayAt17)

        assertEquals(listOf(pancakes, pasta, dish), assumed())
        assertEquals(setOf(dinner.id), portions().map { it.mealId }.toSet())
        assertEquals(emptyList(), portions(date = LocalDate(2026, 1, 6)))
    }

    @Test
    fun addedFood_isStoredTogetherWithItsUsePlan() = runEatingTest {
        eventStore.writes.clear()

        fixture.add(pancakes, addedAt = mondayAt17)

        assertEquals(
            listOf(StashCreatedEvent::class, BatchAddedEvent::class, UsePlanSetEvent::class),
            eventStore.writes.single().map { it::class },
        )
    }

    @Test
    fun batchWithoutAUsePlan_isNotAssumed() = runEatingTest {
        stashService.addFoods(listOf(pasta), stashId = null, addedAt = mondayAt17)
        fixture.add(pancakes, addedAt = mondayAt17)

        assertEquals(listOf(pancakes), assumed())
        val pancakesId = stashService.observeBatches().first().last().id
        assertEquals(setOf(pancakesId), service.observeUsePlans().first().keys)
    }

    @Test
    fun logging2Of10PancakesTheNextDay_leaves8AssumedForMonday() = runEatingTest {
        fixture.add(pancakes, addedAt = mondayAt17)

        log(pancakes.copy(quantity = servings(2.0)))

        assertEquals(listOf(pancakes.copy(quantity = servings(8.0))), assumed())
    }

    @Test
    fun loggingARecipeWith200gOf1000gPasta_leaves800gAssumed() = runEatingTest {
        fixture.add(pasta, addedAt = mondayAt17)

        log(recipe(grams(300.0), pasta.copy(quantity = grams(200.0)), food("Oil", grams(100.0))))

        assertEquals(listOf(pasta.copy(quantity = grams(800.0))), assumed())
    }

    @Test
    fun batchMovedToAnotherStash_staysAssumedInTheSameMeal() = runEatingTest {
        val work = StashId()
        fixture.add(pasta, addedAt = mondayAt17)
        val before = portions()
        stashService.handle(StashListCommand.Create(work, "Work"))

        stashService.moveBatch(before.single().batchId, work)

        assertEquals(work, stashService.observeBatches().first().single().stashId)
        assertEquals(before, portions())
    }

    @Test
    fun assumedFood_countsForTheFirstProfileOnly() = runEatingTest {
        fixture.add(pasta, addedAt = mondayAt17)

        assertEquals(1, portions(first.id).size)
        assertEquals(emptyList(), portions(second.id))
    }

    @Test
    fun onlyPeriodChosen_takesTheMealsShownButRemembersOnlyThePeriod() = runEatingTest {
        val shown = UseChoice(UsePeriod.Months(3), setOf(breakfast.id))

        add(Purchase(rice, UseChoice(UsePeriod.Days(3)), lastChoice = shown))

        val plan = service.observeUsePlans().first().values.single()
        assertEquals(
            LocalDate(2026, 1, 7) to setOf(breakfast.id),
            plan.lastDay to plan.suitedMeals,
        )
        assertEquals(
            UseChoice(UsePeriod.Days(3)),
            service.observeHabits().first().choiceFor(rice.id),
        )
    }

    @Test
    fun severalFoodsWithTheirOwnChoices_areStoredAndRememberedInOneWrite() = runEatingTest {
        val dish = recipe(grams(900.0), pasta)
        val twoDays = UseChoice(UsePeriod.Days(2), setOf(dinner.id))
        eventStore.writes.clear()

        add(purchase(rice, threeMonths), purchase(dish, twoDays))

        assertEquals(1, eventStore.writes.size)
        val habits = service.observeHabits().first()
        assertEquals(threeMonths, habits.choiceFor(rice.id))
        assertEquals(twoDays, habits.choiceFor(dish.id))
        assertEquals(
            listOf(LocalDate(2026, 4, 4), LocalDate(2026, 1, 6)),
            service.observeUsePlans().first().values.map { it.lastDay },
        )
    }

    @Test
    fun oldFoodGetsAPlanAfterItsMealToday_startsTomorrow() = runEatingTest {
        val cereal = food("Cereal", grams(600.0))
        stashService.addFoods(listOf(cereal), stashId = null, addedAt = mondayAt17 - 60.days)

        service.changeUsePlan(
            onlyBatch(),
            UseChoice(UsePeriod.Days(7), setOf(breakfast.id)),
            mondayAt17 + 3.hours,
        )

        assertEquals(emptyList(), portions())
        assertEquals(100.0, portions(date = LocalDate(2026, 1, 6)).single().food.grams, 0.01)
    }

    @Test
    fun oneMonthExtendedToThree_keepsPastDaysAndCountsLessOnComingOnes() = runEatingTest {
        val forDinner = UseChoice(UsePeriod.Months(1), setOf(dinner.id))
        add(purchase(food("Rice", grams(3100.0)), forDinner))
        suspend fun gramsOn(date: LocalDate) = portions(date = date).single().food.grams
        val lastPastDay = LocalDate(2026, 1, 14)

        service.changeUsePlan(
            onlyBatch(),
            UseChoice(UsePeriod.Months(3), setOf(dinner.id)),
            mondayAt17 + 10.days,
        )

        // 10 of 31 dinners are over, and 2100 g is left for the 90 from January 15 to April 14.
        assertEquals(100.0, gramsOn(monday), 0.01)
        assertEquals(100.0, gramsOn(lastPastDay), 0.01)
        assertEquals(2100.0 / 90, gramsOn(LocalDate(2026, 1, 15)), 0.01)
        assertEquals(2100.0 / 90, gramsOn(LocalDate(2026, 4, 14)), 0.01)
        assertEquals(emptyList(), portions(date = LocalDate(2026, 4, 15)))
    }

    @Test
    fun nothingTouchedOnAnOlderBatch_keepsPlanAndRememberedChoice() = runEatingTest {
        val oneBreakfast = UseChoice(UsePeriod.OneMeal, setOf(breakfast.id))
        add(purchase(rice, oneBreakfast))
        val older = onlyBatch()
        val forDinner = threeMonths.copy(suitedMeals = setOf(dinner.id))
        add(purchase(rice, forDinner))
        val before = service.observeUsePlans().first()

        service.changeUsePlan(older, UseChoice(), mondayAt17 + 1.days)

        assertEquals(before, service.observeUsePlans().first())
        assertEquals(forDinner, service.observeHabits().first().choiceFor(rice.id))
    }

    @Test
    fun onlyPeriodChanged_keepsTheMealsOfTheBatchAndTheRememberedOnes() = runEatingTest {
        add(purchase(rice, UseChoice(UsePeriod.OneMeal, setOf(breakfast.id))))
        val older = onlyBatch()
        add(purchase(rice, UseChoice(suitedMeals = setOf(dinner.id))))

        service.changeUsePlan(older, UseChoice(UsePeriod.Days(3)), mondayAt17 + 1.days)

        assertEquals(
            setOf(breakfast.id),
            service.observeUsePlans().first().getValue(older).suitedMeals,
        )
        assertEquals(
            UseChoice(UsePeriod.Days(3), setOf(dinner.id)),
            service.observeHabits().first().choiceFor(rice.id),
        )
    }

    @Test
    fun oldFoodWithARememberedChoice_getsThatOneWhenNothingIsTouched() = runEatingTest {
        stashService.addFoods(listOf(rice), stashId = null, addedAt = mondayAt17 - 60.days)
        val old = onlyBatch()
        add(purchase(rice, UseChoice(UsePeriod.Days(3), setOf(dinner.id))))

        service.changeUsePlan(old, UseChoice(), mondayAt17)

        val plan = service.observeUsePlans().first().getValue(old)
        assertEquals(
            LocalDate(2026, 1, 7) to setOf(dinner.id),
            plan.lastDay to plan.suitedMeals,
        )
    }

    @Test
    fun onlyMealsChosenForLittleRice_stillAsksAbout5Kilograms() = runEatingTest {
        add(purchase(food("Rice", grams(100.0)), UseChoice(suitedMeals = setOf(dinner.id))))

        val remembered = service.observeHabits().first().choiceFor(rice.id)

        assertTrue(food("Rice", grams(5000.0)).needsUsePeriod(remembered))
        assertEquals(dinner.id, portions().single().mealId)
    }

    @Test
    fun deletedProductAndRecipe_haveNoChoiceToReuse() = runEatingTest {
        val product = UserProductId()
        val recipe = UserRecipeId()
        val ids =
            listOf(
                FoodSnapshotId.UserProduct(product.value),
                FoodSnapshotId.UserRecipe(recipe.value),
            )
        add(*ids.map { purchase(rice.withId(it), threeMonths) }.toTypedArray())
        val handler = ForgetDeletedFoodHandler(service)

        handler.handle(UserProductDeletedEvent(product, DeleteStrategy.Delete))
        assertEquals(ids.drop(1).toSet(), service.observeHabits().first().useChoices.keys)

        handler.handle(UserRecipeDeletedEvent(recipe, DeleteStrategy.Delete))
        assertEquals(emptySet(), service.observeHabits().first().useChoices.keys)
    }

    @Test
    fun rememberedSuitedMealDeleted_foodSuitsEveryMeal() = runEatingTest {
        add(purchase(pancakes, UseChoice(UsePeriod.OneMeal, setOf(breakfast.id))))
        assertEquals(breakfast.id, portions().single().mealId)

        fixture.mealPlanService.handle(MealPlanCommand.UpdateMeals(listOf(lunch, dinner)))
        val remembered = service.observeHabits().first().choiceFor(pancakes.id)
        add(Purchase(pancakes, lastChoice = remembered))

        assertEquals(List(2) { dinner.id }, portions().map { it.mealId })
    }

    @Test
    fun foodFromBeforeUsePlans_isAssumedOnceItGetsOne() = runEatingTest {
        stashService.addFoods(listOf(rice), stashId = null, addedAt = mondayAt17 - 60.days)
        assertEquals(emptyList(), portions())

        service.changeUsePlan(
            onlyBatch(),
            UseChoice(UsePeriod.Days(3), setOf(dinner.id)),
            mondayAt17,
        )

        assertEquals(listOf(1000.0), portions().map { it.food.grams })
        assertEquals(
            UseChoice(UsePeriod.Days(3), setOf(dinner.id)),
            service.observeHabits().first().choiceFor(rice.id),
        )
    }

    @Test
    fun suitedMealsChangedWithoutAPeriod_keepsTheRememberedPeriod() = runEatingTest {
        add(purchase(rice, threeMonths))

        service.changeUsePlan(
            onlyBatch(),
            UseChoice(suitedMeals = setOf(lunch.id)),
            mondayAt17 + 1.days,
        )

        assertEquals(
            LocalDate(2026, 4, 4),
            service.observeUsePlans().first().values.single().lastDay,
        )
        assertEquals(
            threeMonths.copy(suitedMeals = setOf(lunch.id)),
            service.observeHabits().first().choiceFor(rice.id),
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun portions_followAPlanChangeWhileObserved() = runEatingTest {
        fixture.add(rice, addedAt = mondayAt17)
        val meals = mutableListOf<List<MealId>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            service.observePortions(first.id, monday).collect { portions ->
                meals += portions.map { it.mealId }
            }
        }

        service.changeUsePlan(
            onlyBatch(),
            UseChoice(UsePeriod.OneMeal, setOf(lunch.id)),
            mondayAt17,
        )

        assertEquals(listOf(listOf(dinner.id), listOf(lunch.id)), meals)
    }

    @Test
    fun allDayMealChosenForOtherFood_getsFoodWithoutSuitedMeals() = runEatingTest {
        val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
        val meals = listOf(breakfast, lunch, dinner)
        fixture.mealPlanService.handle(MealPlanCommand.UpdateMeals(meals + snacks))
        fixture.add(pasta, addedAt = mondayAt17)

        service.chooseOtherFoodMeal(snacks.id)
        assertEquals(listOf(snacks.id), portions().map { it.mealId })

        fixture.mealPlanService.handle(MealPlanCommand.UpdateMeals(meals))
        assertEquals(listOf(dinner.id), portions().map { it.mealId })
    }

    @Test
    fun allAssumedFoodOfDinnerSkipped_movesOnInOneWriteAndIsRestoredByUndo() = runEatingTest {
        val tuesday = LocalDate(2026, 1, 6)
        add(
            purchase(rice, UseChoice(UsePeriod.Days(3), setOf(dinner.id))),
            purchase(pasta, UseChoice(UsePeriod.OneMeal, setOf(dinner.id))),
        )
        val before = portions()
        val beforeOnTuesday = portions(date = tuesday)
        eventStore.writes.clear()

        service.skip(before)

        assertEquals(
            List(2) { SkipAddedEvent::class },
            eventStore.writes.single().map { it::class },
        )
        assertEquals(emptyList(), portions())
        assertEquals(listOf(1500.0, 1000.0), portions(date = tuesday).map { it.food.grams })

        service.undoSkip(before)

        assertEquals(before, portions())
        assertEquals(beforeOnTuesday, portions(date = tuesday))
    }

    @Test
    fun snacksSkippedBeforeDinner_moveToDinnerAndComeBackOnUndo() = runEatingTest {
        val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
        fixture.mealPlanService.handle(
            MealPlanCommand.UpdateMeals(listOf(breakfast, lunch, dinner, snacks))
        )
        fixture.add(pasta, addedAt = mondayAt17 - 2.hours)
        val inSnacks = portions()

        service.skip(inSnacks)
        assertEquals(listOf(dinner.id), portions().map { it.mealId })

        service.undoSkip(inSnacks)
        assertEquals(inSnacks, portions())
        assertEquals(listOf(snacks.id), inSnacks.map { it.mealId })
    }

    @Test
    fun oneOfTwoBatchesOfTheSameFoodSkipped_keepsTheOther() = runEatingTest {
        fixture.add(pasta, pasta, addedAt = mondayAt17)
        val (skipped, other) = portions()

        service.skip(listOf(skipped))

        assertEquals(listOf(other), portions())
    }

    @Test
    fun skippedTwiceAndUndoneTwice_storesEachOnce() = runEatingTest {
        fixture.add(pasta, addedAt = mondayAt17)
        val portions = portions()
        eventStore.writes.clear()

        repeat(2) { service.skip(portions) }
        repeat(2) { service.undoSkip(portions) }

        assertEquals(
            listOf(SkipAddedEvent::class, SkipUndoneEvent::class),
            eventStore.writes.flatten().map { it::class },
        )
    }

    @Test
    fun skippedBatchMovedToAnotherStash_staysSkipped() = runEatingTest {
        val work = StashId()
        fixture.add(pasta, addedAt = mondayAt17)
        stashService.handle(StashListCommand.Create(work, "Work"))
        service.skip(portions())

        stashService.moveBatch(onlyBatch(), work)

        assertEquals(work, stashService.observeBatches().first().single().stashId)
        assertEquals(emptyList(), portions())
    }

    private fun MeasuredFoodSnapshot.withId(id: FoodSnapshotId.Tracked) =
        copy(snapshot = (snapshot as TrackedLeafFoodSnapshot).copy(id = id))

    private fun purchase(food: MeasuredFoodSnapshot, choice: UseChoice) =
        Purchase(food, choice, lastChoice = UseChoice())

    private suspend fun add(vararg purchases: Purchase) =
        service.addFoods(purchases.toList(), stashId = null, addedAt = mondayAt17)

    private suspend fun onlyBatch() = stashService.observeBatches().first().single().id

    private fun runEatingTest(block: suspend TestScope.() -> Unit) = runTest {
        fixture.setUp()
        block()
    }

    private suspend fun portions(profileId: ProfileId = first.id, date: LocalDate = monday) =
        service.observePortions(profileId, date).first()

    private suspend fun assumed() = portions().map { it.food }

    private suspend fun log(food: MeasuredFoodSnapshot) =
        stashService.takeFood(
            FoodDiaryEntry(
                id = FoodDiaryEntryId(),
                profileIds = setOf(first.id),
                snapshot = food,
                timestamp = mondayAt17 + 1.days - 4.hours,
                mealId = lunch.id,
            )
        )
}
