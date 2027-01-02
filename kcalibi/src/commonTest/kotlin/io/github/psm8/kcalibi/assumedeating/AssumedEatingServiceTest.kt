package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.DeleteStrategy
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlanCommand
import com.maksimowiczm.foodyou.userproduct.domain.UserProductDeletedEvent
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeDeletedEvent
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import io.github.psm8.kcalibi.packaging.PackagingWeightService
import io.github.psm8.kcalibi.stash.addFoods
import io.github.psm8.kcalibi.stash.domain.BatchAddedEvent
import io.github.psm8.kcalibi.stash.domain.StashCorrectionReason
import io.github.psm8.kcalibi.stash.domain.StashCreatedEvent
import io.github.psm8.kcalibi.stash.domain.StashId
import io.github.psm8.kcalibi.stash.domain.StashListCommand
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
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
    private val mondayAt7 = mondayAt17 - 10.hours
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
    private val threeMonths = ChosenPlan(UsePeriod.Months(3), emptySet())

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
        val shown = ChosenPlan(UsePeriod.Months(3), setOf(breakfast.id))

        add(Purchase(rice, ChosenPlan(UsePeriod.Days(3)), lastChoice = shown))

        val plan = service.observeUsePlans().first().values.single()
        assertEquals(
            LocalDate(2026, 1, 7) to setOf(breakfast.id),
            plan.lastDay to plan.suitedMeals,
        )
        assertEquals(
            ChosenPlan(UsePeriod.Days(3)),
            service.observeHabits().first().choiceFor(rice.id),
        )
    }

    @Test
    fun severalFoodsWithTheirOwnChoices_areStoredAndRememberedInOneWrite() = runEatingTest {
        val dish = recipe(grams(900.0), pasta)
        val twoDays = ChosenPlan(UsePeriod.Days(2), setOf(dinner.id))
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
    fun riceWithoutAUsePlanOrChoice_isSpreadOverAWeekFromTodayWhichIsNotRemembered() =
        runEatingTest {
            addWithoutUsePlan(food("Rice", grams(700.0)))

            service.planFoodWithoutUsePlan(mondayAt7)

            assertEquals((5..11).associateWith { 100 }, gramsByDay())
            assertEquals(emptyMap(), service.observeHabits().first().chosenPlans)
        }

    @Test
    fun foodWithoutAUsePlanWithOnlyMealsRemembered_lastsAWeekOfThemFromTheNextOne() =
        runEatingTest {
            add(purchase(rice, ChosenPlan(suitedMeals = setOf(breakfast.id))))
            stashService.correctAmount(onlyBatch(), grams(0.0), StashCorrectionReason.ThrownAway)
            addWithoutUsePlan(food("Rice", grams(600.0)))

            service.planFoodWithoutUsePlan(mondayAt17)

            assertEquals((6..11).associateWith { 100 }, gramsByDay())
            assertEquals(setOf(breakfast.id), fixture.portions().map { it.mealId }.toSet())
        }

    @Test
    fun oneMonthExtendedToThree_keepsPastDaysAndCountsLessOnComingOnes() = runEatingTest {
        val forDinner = ChosenPlan(UsePeriod.Months(1), setOf(dinner.id))
        add(purchase(food("Rice", grams(3100.0)), forDinner))
        suspend fun gramsOn(date: LocalDate) = portions(date = date).single().food.grams
        val lastPastDay = LocalDate(2026, 1, 14)

        service.changeUsePlan(
            onlyBatch(),
            ChosenPlan(UsePeriod.Months(3), setOf(dinner.id)),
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
        val oneBreakfast = ChosenPlan(UsePeriod.OneMeal, setOf(breakfast.id))
        add(purchase(rice, oneBreakfast))
        val older = onlyBatch()
        val forDinner = threeMonths.copy(suitedMeals = setOf(dinner.id))
        add(purchase(rice, forDinner))
        val before = service.observeUsePlans().first()

        service.changeUsePlan(older, ChosenPlan(), mondayAt17 + 1.days)

        assertEquals(before, service.observeUsePlans().first())
        assertEquals(forDinner, service.observeHabits().first().choiceFor(rice.id))
    }

    @Test
    fun onlyPeriodChanged_keepsTheMealsOfTheBatchAndTheRememberedOnes() = runEatingTest {
        add(purchase(rice, ChosenPlan(UsePeriod.OneMeal, setOf(breakfast.id))))
        val older = onlyBatch()
        add(purchase(rice, ChosenPlan(suitedMeals = setOf(dinner.id))))

        service.changeUsePlan(older, ChosenPlan(UsePeriod.Days(3)), mondayAt17 + 1.days)

        assertEquals(
            setOf(breakfast.id),
            service.observeUsePlans().first().getValue(older).suitedMeals,
        )
        assertEquals(
            ChosenPlan(UsePeriod.Days(3), setOf(dinner.id)),
            service.observeHabits().first().choiceFor(rice.id),
        )
    }

    @Test
    fun foodWithoutAUsePlanWithARememberedChoice_isSpreadLikeThatFromToday() = runEatingTest {
        addWithoutUsePlan(rice)
        val old = onlyBatch()
        add(purchase(rice, ChosenPlan(UsePeriod.Days(3), setOf(dinner.id))))

        service.planFoodWithoutUsePlan(mondayAt17)

        val plan = service.observeUsePlans().first().getValue(old)
        assertEquals(
            LocalDate(2026, 1, 7) to setOf(dinner.id),
            plan.lastDay to plan.suitedMeals,
        )
    }

    @Test
    fun twoFoodsAndTwoBatchesOfOneWithoutAUsePlan_allGetOne() = runEatingTest {
        listOf(rice, rice, pasta).forEach { addWithoutUsePlan(it) }

        service.planFoodWithoutUsePlan(mondayAt17)

        assertEquals(
            stashService.observeBatches().first().map { it.id }.toSet(),
            service.observeUsePlans().first().keys,
        )
    }

    @Test
    fun useOfABatchThatWasUsedUpMeanwhileChanged_storesNothing() = runEatingTest {
        add(purchase(rice, threeMonths))
        val usedUp = onlyBatch()
        stashService.correctAmount(usedUp, grams(0.0), StashCorrectionReason.ThrownAway)
        eventStore.writes.clear()

        service.changeUsePlan(usedUp, ChosenPlan(UsePeriod.Days(3)), mondayAt17)

        assertEquals(emptyList(), eventStore.writes.flatten())
    }

    @Test
    fun appStartedAgainTheNextDay_keepsAllUsePlans() = runEatingTest {
        addWithoutUsePlan(rice)
        add(purchase(pasta, threeMonths))
        service.planFoodWithoutUsePlan(mondayAt17)
        val before = service.observeUsePlans().first()
        assertEquals(2, before.size)

        service.planFoodWithoutUsePlan(mondayAt17 + 1.days)

        assertEquals(before, service.observeUsePlans().first())
    }

    @Test
    fun withoutAProfile_foodGetsItsUsePlanOnALaterStart() = runTest {
        fixture.addMeals()
        assertPlannedOnlyAfter { fixture.addProfiles() }
    }

    @Test
    fun withoutAMealPlan_foodGetsItsUsePlanOnALaterStart() = runTest {
        fixture.addProfiles()
        assertPlannedOnlyAfter { fixture.addMeals() }
    }

    @Test
    fun pancakesWithoutAUsePlanEatenUpAfterTheirServingShrank_getNoUsePlan() = runEatingTest {
        addWithoutUsePlan(pancakes)
        log(pancakes.copy(quantity = grams(300.0)))
        stashService.changeFood(
            pancakes.snapshot as TrackedLeafFoodSnapshot,
            servingQuantity = 20.grams.toAbsoluteQuantity(),
            packageQuantity = null,
        )
        eventStore.writes.clear()

        service.planFoodWithoutUsePlan(mondayAt17)

        assertEquals(emptyList(), eventStore.writes.flatten())
    }

    @Test
    fun onlyMealsChosenForLittleRice_stillAsksAbout5Kilograms() = runEatingTest {
        add(purchase(food("Rice", grams(100.0)), ChosenPlan(suitedMeals = setOf(dinner.id))))

        val remembered = service.observeHabits().first().choiceFor(rice.id)

        assertTrue(food("Rice", grams(5000.0)).needsUsePeriod(remembered, dailyGoal = null))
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
        val handler =
            ForgetDeletedFoodHandler(
                service,
                PackagingWeightService(fixture.eventStore, InMemoryEventNotifier()),
            )

        handler.handle(UserProductDeletedEvent(product, DeleteStrategy.Delete))
        assertEquals(ids.drop(1).toSet(), service.observeHabits().first().chosenPlans.keys)

        handler.handle(UserRecipeDeletedEvent(recipe, DeleteStrategy.Delete))
        assertEquals(emptySet(), service.observeHabits().first().chosenPlans.keys)
    }

    @Test
    fun rememberedSuitedMealDeleted_foodSuitsEveryMeal() = runEatingTest {
        add(purchase(pancakes, ChosenPlan(UsePeriod.OneMeal, setOf(breakfast.id))))
        assertEquals(breakfast.id, portions().single().mealId)

        fixture.mealPlanService.handle(MealPlanCommand.UpdateMeals(listOf(lunch, dinner)))
        val remembered = service.observeHabits().first().choiceFor(pancakes.id)
        add(Purchase(pancakes, lastChoice = remembered))

        assertEquals(List(2) { dinner.id }, portions().map { it.mealId })
    }

    @Test
    fun suitedMealsChangedWithoutAPeriod_keepsTheRememberedPeriod() = runEatingTest {
        add(purchase(rice, threeMonths))

        service.changeUsePlan(
            onlyBatch(),
            ChosenPlan(suitedMeals = setOf(lunch.id)),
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
            ChosenPlan(UsePeriod.OneMeal, setOf(lunch.id)),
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
            purchase(rice, ChosenPlan(UsePeriod.Days(3), setOf(dinner.id))),
            purchase(pasta, ChosenPlan(UsePeriod.OneMeal, setOf(dinner.id))),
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

    private fun purchase(food: MeasuredFoodSnapshot, choice: ChosenPlan) =
        Purchase(food, choice, lastChoice = ChosenPlan())

    private suspend fun add(vararg purchases: Purchase) =
        service.addFoods(purchases.toList(), stashId = null, addedAt = mondayAt17)

    private suspend fun addWithoutUsePlan(food: MeasuredFoodSnapshot) =
        stashService.addFoods(listOf(food), stashId = null, addedAt = mondayAt17 - 60.days)

    private suspend fun assertPlannedOnlyAfter(addMissing: suspend () -> Unit) {
        addWithoutUsePlan(rice)
        service.planFoodWithoutUsePlan(mondayAt17)
        assertEquals(emptyMap(), service.observeUsePlans().first())

        addMissing()
        service.planFoodWithoutUsePlan(mondayAt17 + 1.days)

        assertEquals(
            listOf(LocalDate(2026, 1, 12)),
            service.observeUsePlans().first().values.map { it.lastDay },
        )
    }

    /** What is assumed on each day of January 2026 that has any. */
    private suspend fun gramsByDay(): Map<Int, Int> =
        fixture
            .portions()
            .groupBy { it.date.day }
            .mapValues { (_, portions) ->
                portions.sumOf { it.food.grams }.roundToInt()
            }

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
