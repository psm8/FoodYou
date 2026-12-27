package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchAmount
import com.maksimowiczm.foodyou.stash.domain.BatchCommand
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.TakenFood
import com.maksimowiczm.foodyou.stash.domain.apply
import com.maksimowiczm.foodyou.stash.domain.batchDecider
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.random.nextInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant

class AssumedPortionTest {
    private val breakfast = meal("Breakfast", from = 7, until = 9)
    private val dinner = meal("Dinner", from = 16, until = 18)
    private val nightSnack = meal("Night snack", from = 22, until = 2)
    private val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
    private val meals = AssumedMeals(MealPlan(listOf(breakfast, dinner, nightSnack)))

    @Test
    fun salad300gAddedAt17_isAssumedForDinnerThatDay() {
        val salad = batch()

        assertEquals(
            listOf(AssumedPortion(salad.id, salad.snapshot, LocalDate(2026, 1, 10), dinner.id)),
            portions(salad, LocalDateTime.parse("2026-01-10T17:00")),
        )
    }

    @Test
    fun addedAt12BetweenMeals_isAssumedForTheNearestOne() {
        assertMeal(breakfast, LocalDate(2026, 1, 10), LocalDateTime.parse("2026-01-10T12:00"))
        assertMeal(dinner, LocalDate(2026, 1, 10), LocalDateTime.parse("2026-01-10T13:00"))
    }

    @Test
    fun addedAroundMidnight_countsOnTheDayItWasAdded() {
        assertMeal(nightSnack, LocalDate(2026, 1, 10), LocalDateTime.parse("2026-01-10T23:59"))
        // The meal that began the evening before, as for food logged at that time.
        assertMeal(nightSnack, LocalDate(2026, 1, 11), LocalDateTime.parse("2026-01-11T00:00"))
        assertMeal(nightSnack, LocalDate(2026, 1, 11), LocalDateTime.parse("2026-01-11T01:30"))
    }

    @Test
    fun randomPurchasesEntriesAndSkips_portionsAndLoggedFoodAddUpToWhatWasBought() {
        repeat(500) { seed ->
            val random = Random(seed)
            val meals = random.mealPlan()
            val usePlans = random.usePlans(meals)
            var batch = batch(random.quantity())
            val bought = batch.snapshot.grams
            val logged = mutableMapOf<FoodDiaryEntryId, Double>()
            val entries = List(4) { FoodDiaryEntryId() }

            repeat(random.nextInt(0..8)) {
                // Eating all of it closes the batch, which then keeps what was logged.
                if (batch.isClosed) return@repeat
                val entry = entries.random(random)
                val available = bought - logged.filterKeys { it != entry }.values.sum()
                val eaten = available * listOf(0.0, random.nextDouble(), 1.0).random(random)
                batch = batch.eat(entry, eaten)
                logged[entry] = eaten
            }

            val skips = random.skips(batch, usePlans, meals)
            val portions = portions(batch, usePlans, meals, skips)
            assertTrue(portions.none { it.skip in skips }, "seed $seed")
            val assumed = portions.sumOf { it.food.grams }
            assertEquals(bought, assumed + logged.values.sum(), 0.01, "seed $seed")
            assertEquals(
                batch.snapshot.kilocalories,
                portions.sumOf { it.food.kilocalories } + logged.values.sum() * KCAL_PER_GRAM,
                0.1,
                "seed $seed",
            )
            assertTrue(
                portions.all { it.mealId in meals.mealPlan.meals.map(Meal::id) },
                "seed $seed",
            )
            assertEquals(
                portions.size,
                portions.distinctBy { it.date to it.mealId }.size,
                "seed $seed",
            )
        }
    }

    @Test
    fun randomSkip_keepsEveryEarlierPortion() {
        repeat(500) { seed ->
            val random = Random(seed)
            val meals = random.mealPlan()
            val usePlans = random.usePlans(meals)
            val batch = batch()
            val skips = random.skips(batch, usePlans, meals)
            val before = portions(batch, usePlans, meals, skips)
            val skipped = random.nextInt(before.indices)

            val after = portions(batch, usePlans, meals, skips + before[skipped].skip)

            assertEquals(before.take(skipped), after.take(skipped), "seed $seed")
            assertEquals(300.0, after.sumOf { it.food.grams }, 0.01, "seed $seed")
        }
    }

    @Test
    fun randomOneMealSkippedAgainAndAgain_movesToTheNextSuitedMealThatIsNotOver() {
        repeat(500) { seed ->
            val random = Random(seed)
            val mealPlan = random.mealPlan().mealPlan
            val suited = mealPlan.meals.shuffled(random).take(random.nextInt(1..3))
            val start = random.dateTime()
            val plan = UsePlan(start, null, suited.map { it.id }.toSet(), random.nextBoolean())
            val comingMeals =
                (0..9)
                    .map { start.date.plus(it, DateTimeUnit.DAY) }
                    .flatMap { day ->
                        mealPlan.meals
                            .filter { it in suited }
                            .filter { day > start.date || it.end >= start.time.toSecondOfDay() }
                            .sortedBy { it.end }
                            .map { Skip(day, it.id) }
                    }
            var skips: Skips = emptySet()

            repeat(8) {
                val portions = portions(batch(), listOf(plan), AssumedMeals(mealPlan), skips)
                val portion = portions.single().skip
                if (skips.isNotEmpty())
                    assertEquals(comingMeals.first { it !in skips }, portion, "seed $seed")
                skips = skips + portion
            }
        }
    }

    @Test
    fun saladInSnacksSkippedBeforeDinner_movesToTodaysDinnerAndThenToTomorrow() {
        val lunch = meal("Lunch", from = 12, until = 15)
        val dinner = meal("Dinner", from = 18, until = 21)
        val meals = AssumedMeals(MealPlan(listOf(lunch, dinner, snacks)))
        val salad = plan("2026-01-10T16:30", UsePeriod.OneMeal)

        assertMeals(salad, "2026-01-10" to snacks, meals = meals)
        assertMeals(salad, "2026-01-10" to dinner, meals = meals, skips = skips(10 to snacks))
        assertMeals(
            salad,
            "2026-01-11" to lunch,
            meals = meals,
            skips = skips(10 to snacks, 10 to dinner),
        )
    }

    @Test
    fun foodBoughtAfterMidnightAndSkipped_movesToTheNextMealOfThatDay() {
        val food = plan("2026-01-10T01:00", UsePeriod.OneMeal)

        assertMeals(food, "2026-01-10" to nightSnack)
        assertMeals(food, "2026-01-10" to breakfast, skips = skips(10 to nightSnack))
        assertMeals(
            food,
            "2026-01-11" to breakfast,
            skips = skips(10 to nightSnack, 10 to breakfast, 10 to dinner),
        )
    }

    @Test
    fun planChangedAfterTheDinnerThatGotSkippedSnacks_keepsThatDinner() {
        val meals = AssumedMeals(MealPlan(listOf(breakfast, dinner, snacks)))
        val month = plan("2026-01-10T10:00", UsePeriod.Months(1), breakfast)
        val oneMeal = laterPlan("2026-01-12T12:00", UsePeriod.OneMeal)
        val afterDinner = laterPlan("2026-01-12T20:00", UsePeriod.Days(3), dinner)
        val beforeDinner = laterPlan("2026-01-12T15:00", UsePeriod.Days(3), dinner)
        fun mealsAfter(change: UsePlan) =
            portions(batch(), listOf(month, oneMeal, change), meals, skips(12 to snacks))
                .filter { it.date.day >= 12 }
                .drop(1)
                .map { it.date.day to it.mealId }

        assertEquals(listOf(12 to dinner.id), mealsAfter(afterDinner))
        assertEquals(
            listOf(12 to dinner.id, 13 to dinner.id, 14 to dinner.id),
            mealsAfter(beforeDinner),
        )
    }

    @Test
    fun snacksSkippedInsideAPeriod_moveToTheNextDay() {
        val meals = AssumedMeals(MealPlan(listOf(breakfast, dinner, snacks)))

        assertEquals(
            listOf(10 to 60, 11 to 80, 11 to 80, 11 to 80),
            portions(
                    batch(),
                    listOf(plan("2026-01-10T12:00", UsePeriod.Days(2))),
                    meals,
                    skips(10 to snacks),
                )
                .rounded()
                .map { (date, _, grams) -> date.day to grams },
        )
    }

    @Test
    fun first3Of7DinnersSkipped_counts175gInEachOfTheLast4() {
        val week = plan("2026-01-10T10:00", UsePeriod.Days(7), dinner)

        assertEquals(
            List(4) { Triple(LocalDate(2026, 1, 13 + it), dinner.id, 175) },
            portions(
                    batch(grams(700.0)),
                    listOf(week),
                    skips = skips(10 to dinner, 11 to dinner, 12 to dinner),
                )
                .rounded(),
        )
    }

    @Test
    fun thirdOf7DinnersSkipped_keepsTheFirst2AndTheEndOfThePeriod() {
        val week = plan("2026-01-10T10:00", UsePeriod.Days(7), dinner)

        assertEquals(
            listOf(10 to 100, 11 to 100, 13 to 125, 14 to 125, 15 to 125, 16 to 125),
            portions(batch(grams(700.0)), listOf(week), skips = skips(12 to dinner))
                .rounded()
                .map { (date, _, grams) -> date.day to grams },
        )
    }

    @Test
    fun skippedFoodWithNoMealLeft_movesToTheNextSuitedMealThatIsNotSkipped() {
        val oneMeal = plan("2026-01-10T08:00", UsePeriod.OneMeal)
        assertMeals(oneMeal, "2026-01-10" to dinner, skips = skips(10 to breakfast))
        assertMeals(
            oneMeal,
            "2026-01-11" to breakfast,
            skips = skips(10 to breakfast, 10 to dinner, 10 to nightSnack),
        )

        val twoDays = plan("2026-01-10T10:00", UsePeriod.Days(2), dinner)
        assertMeals(
            twoDays,
            "2026-01-10" to dinner,
            "2026-01-12" to dinner,
            skips = skips(11 to dinner),
        )
        assertMeals(
            twoDays,
            "2026-01-13" to dinner,
            skips = skips(10 to dinner, 11 to dinner, 12 to dinner),
        )
    }

    @Test
    fun planChangedAfterASkip_keepsTheSkipAndSpreadsWhatItLeft() {
        val week = plan("2026-01-10T10:00", UsePeriod.Days(7), dinner)
        val changed = laterPlan("2026-01-12T17:00", UsePeriod.Days(4), dinner)

        // 100 g on the 10th. The 11th and the 12th are skipped, which leaves 600 g for 3 dinners.
        assertEquals(
            listOf(10 to 100, 13 to 200, 14 to 200, 15 to 200),
            portions(
                    batch(grams(700.0)),
                    listOf(week, changed),
                    skips = skips(11 to dinner, 12 to dinner),
                )
                .rounded()
                .map { (date, _, grams) -> date.day to grams },
        )
    }

    @Test
    fun planChangedAfterASkippedOneMeal_spreadsOnlyWhatHasNotMovedToAnEndedMeal() {
        val oneMeal = plan("2026-01-10T17:00", UsePeriod.OneMeal, dinner)
        val skipped = skips(10 to dinner)

        val beforeNextDinner = laterPlan("2026-01-11T10:00", UsePeriod.Days(3), dinner)
        assertEquals(
            List(3) { Triple(LocalDate(2026, 1, 11 + it), dinner.id, 100) },
            portions(batch(), listOf(oneMeal, beforeNextDinner), skips = skipped).rounded(),
        )

        val afterNextDinner = laterPlan("2026-01-11T20:00", UsePeriod.Days(3), dinner)
        assertEquals(
            listOf(Triple(LocalDate(2026, 1, 11), dinner.id, 300)),
            portions(batch(), listOf(oneMeal, afterNextDinner), skips = skipped).rounded(),
        )
    }

    @Test
    fun mealDeletedAfterItWasSkipped_foodIsSpreadOverTheOthers() {
        val twoDays = plan("2026-01-10T10:00", UsePeriod.Days(2), breakfast, dinner)
        val withoutDinner = AssumedMeals(MealPlan(listOf(breakfast, nightSnack)))

        assertMeals(
            twoDays,
            "2026-01-10" to breakfast,
            "2026-01-11" to breakfast,
            meals = withoutDinner,
            skips = skips(10 to dinner, 11 to dinner),
        )
    }

    @Test
    fun meat700gForDinnerOverAWeek_counts100gInEachOf7DinnersFromToday() {
        // Also when it is bought after dinner.
        listOf("2026-01-10T10:00", "2026-01-10T17:00", "2026-01-10T20:00").forEach { start ->
            val plan = plan(start, UsePeriod.Days(7), dinner)

            assertEquals(
                List(7) { Triple(LocalDate(2026, 1, 10 + it), dinner.id, 100) },
                portions(batch(grams(700.0)), listOf(plan)).rounded(),
                start,
            )
        }
    }

    @Test
    fun pancakesForBreakfastAddedAt18_countInTodaysBreakfast() {
        val pancakes = plan("2026-01-10T18:00", UsePeriod.OneMeal, breakfast)

        assertMeals(pancakes, "2026-01-10" to breakfast)
    }

    @Test
    fun oneMeal_isTheCurrentOrNextSuitedMeal() {
        fun oneMeal(time: String, vararg suited: Meal) =
            plan("2026-01-10T$time", UsePeriod.OneMeal, *suited)

        assertMeals(oneMeal("05:00", breakfast, dinner), "2026-01-10" to breakfast)
        assertMeals(oneMeal("17:00", breakfast, dinner), "2026-01-10" to dinner)
        // Breakfast is nearer than dinner but does not suit.
        assertMeals(oneMeal("10:00", dinner, nightSnack), "2026-01-10" to dinner)
        assertMeals(oneMeal("23:00", breakfast, dinner), "2026-01-10" to dinner)
        assertMeals(oneMeal("03:00", nightSnack), "2026-01-10" to nightSnack)
    }

    @Test
    fun periodWithoutSuitedMeals_startsWithTheCurrentMeal() {
        assertMeals(
            plan("2026-01-10T17:00", UsePeriod.Days(2)),
            "2026-01-10" to dinner,
            "2026-01-10" to nightSnack,
            "2026-01-11" to breakfast,
            "2026-01-11" to dinner,
            "2026-01-11" to nightSnack,
        )
    }

    @Test
    fun periodStartedAfterMidnight_hasTheWholeDay() {
        assertMeals(
            plan("2026-01-10T01:00", UsePeriod.Days(1)),
            "2026-01-10" to breakfast,
            "2026-01-10" to dinner,
            "2026-01-10" to nightSnack,
        )
    }

    @Test
    fun allDayMealNextToTimedMeals_getsAShareUntilMidnight() {
        val meals = AssumedMeals(MealPlan(listOf(snacks, breakfast, dinner)))

        assertMeals(
            plan("2026-01-10T20:00", UsePeriod.Days(2)),
            "2026-01-10" to snacks,
            "2026-01-11" to breakfast,
            "2026-01-11" to dinner,
            "2026-01-11" to snacks,
            meals = meals,
        )
        // At noon snacks are the current meal, although dinner ends first.
        val oneMeal = plan("2026-01-10T12:00", UsePeriod.OneMeal, dinner, snacks)
        assertMeals(oneMeal, "2026-01-10" to snacks, meals = meals)
        // At breakfast, which does not suit, snacks are possible and dinner is still to come.
        val atBreakfast = plan("2026-01-10T08:00", UsePeriod.OneMeal, dinner, snacks)
        assertMeals(atBreakfast, "2026-01-10" to snacks, meals = meals)
    }

    @Test
    fun crispsWithoutSuitedMeals_countInTheChosenAllDayMeal() {
        val meals = AssumedMeals(MealPlan(listOf(breakfast, dinner, snacks)), snacks)

        assertMeals(
            plan("2026-01-10T17:00", UsePeriod.Days(2)),
            "2026-01-10" to snacks,
            "2026-01-11" to snacks,
            meals = meals,
        )
        val meat = plan("2026-01-10T17:00", UsePeriod.OneMeal, dinner)
        assertMeals(meat, "2026-01-10" to dinner, meals = meals)
    }

    @Test
    fun changeToSummerTime_dropsNoMeal() {
        // 02:00 becomes 03:00 on the 29th.
        val inTheGap = meal("Night shift", LocalTime(2, 15), LocalTime(2, 45))
        val meals = AssumedMeals(MealPlan(listOf(inTheGap, dinner)))

        assertMeals(
            plan("2026-03-28T17:00", UsePeriod.Days(3)),
            "2026-03-28" to dinner,
            "2026-03-29" to inTheGap,
            "2026-03-29" to dinner,
            "2026-03-30" to inTheGap,
            "2026-03-30" to dinner,
            meals = meals,
        )
    }

    @Test
    fun suitedMealsAllDeleted_everyMealSuits() {
        val deleted = meal("Lunch", from = 12, until = 14)

        assertMeals(
            plan("2026-01-10T06:00", UsePeriod.Days(1), deleted),
            "2026-01-10" to breakfast,
            "2026-01-10" to dinner,
            "2026-01-10" to nightSnack,
        )
        assertMeals(
            plan("2026-01-10T06:00", UsePeriod.Days(1), deleted, dinner),
            "2026-01-10" to dinner,
        )
    }

    @Test
    fun planChangedOnTheThirdDay_keepsEndedMealsAndSpreadsTheRest() {
        val week = plan("2026-01-10T10:00", UsePeriod.Days(7), dinner)
        val changed = laterPlan("2026-01-12T17:00", UsePeriod.Days(10), dinner)

        assertEquals(
            List(2) { Triple(LocalDate(2026, 1, 10 + it), dinner.id, 100) } +
                List(10) { Triple(LocalDate(2026, 1, 12 + it), dinner.id, 50) },
            portions(batch(grams(700.0)), listOf(week, changed)).rounded(),
        )
    }

    @Test
    fun planChangedAfterTheLastMealOfTheDay_startsTomorrow() {
        val week = plan("2026-01-10T10:00", UsePeriod.Days(7), dinner)
        val changed = laterPlan("2026-01-12T20:00", UsePeriod.OneMeal, breakfast, dinner)

        assertEquals(
            List(3) { Triple(LocalDate(2026, 1, 10 + it), dinner.id, 100) } +
                Triple(LocalDate(2026, 1, 13), breakfast.id, 400),
            portions(batch(grams(700.0)), listOf(week, changed)).rounded(),
        )
    }

    @Test
    fun planChangedAfterEverythingWasCounted_changesNothing() {
        val oneMeal = plan("2026-01-10T17:00", UsePeriod.OneMeal)
        val changed = laterPlan("2026-01-11T17:00", UsePeriod.Days(7))

        assertEquals(
            listOf(Triple(LocalDate(2026, 1, 10), dinner.id, 300)),
            portions(batch(), listOf(oneMeal, changed)).rounded(),
        )
    }

    @Test
    fun planChangedAfterMidnight_keepsTheMealThatRunsPastIt() {
        val twoDays = plan("2026-01-10T17:00", UsePeriod.Days(2), nightSnack)
        val changed = laterPlan("2026-01-11T01:00", UsePeriod.Days(3), nightSnack)

        assertEquals(
            listOf(10 to 150, 11 to 50, 12 to 50, 13 to 50),
            portions(batch(), listOf(twoDays, changed)).rounded().map { (date, _, grams) ->
                date.day to grams
            },
        )
    }

    @Test
    fun onlyTheAskedDays_areReturned() {
        val week = plan("2026-01-10T10:00", UsePeriod.Days(7), dinner)
        val second = LocalDate(2026, 1, 11)

        val assumed = AssumedBatch(batch(), listOf(week), skips = emptySet())
        val portions = assumedPortions(assumed, meals, second..second)

        assertEquals(listOf(second), portions.map { it.date })
    }

    private fun assertMeals(
        plan: UsePlan,
        vararg expected: Pair<String, Meal>,
        meals: AssumedMeals = this.meals,
        skips: Skips = emptySet(),
    ) =
        assertEquals(
            expected.map { (date, meal) -> LocalDate.parse(date) to meal.name },
            portions(batch(), listOf(plan), meals, skips).map { portion ->
                portion.date to meals.mealPlan.meals.single { it.id == portion.mealId }.name
            },
        )

    private fun plan(start: String, period: UsePeriod, vararg suited: Meal): UsePlan {
        val time = LocalDateTime.parse(start)
        return UsePlan(
            time,
            period.lastDayFrom(time.date),
            suited.map { it.id }.toSet(),
            isDayOfPurchase = true,
        )
    }

    private fun laterPlan(start: String, period: UsePeriod, vararg suited: Meal) =
        plan(start, period, *suited).copy(isDayOfPurchase = false)

    private fun List<AssumedPortion>.rounded() = map {
        Triple(it.date, it.mealId, it.food.grams.roundToInt())
    }

    private fun assertMeal(meal: Meal, date: LocalDate, start: LocalDateTime) {
        val portion = portions(batch(), start).single()
        assertEquals(meal.id to date, portion.mealId to portion.date)
    }

    private fun portions(batch: Batch, start: LocalDateTime) =
        portions(batch, listOf(UsePlan(start, null, emptySet(), isDayOfPurchase = true)))

    private fun portions(
        batch: Batch,
        usePlans: UsePlans,
        meals: AssumedMeals = this.meals,
        skips: Skips = emptySet(),
    ) =
        assumedPortions(
            AssumedBatch(batch, usePlans, skips),
            meals,
            LocalDate(2026, 1, 1)..LocalDate(2028, 1, 1),
        )

    /** Skips by day of January 2026. */
    private fun skips(vararg skipped: Pair<Int, Meal>): Skips =
        skipped.map { (day, meal) -> Skip(LocalDate(2026, 1, day), meal.id) }.toSet()

    /** In seconds of the day. A meal that lasts all day or runs past midnight ends at midnight. */
    private val Meal.end: Int
        get() {
            val window = timeWindow
            return if (window is Meal.TimeWindow.Range && window.start <= window.end)
                window.end.toSecondOfDay()
            else 24 * 60 * 60
        }

    private val AssumedPortion.skip: Skip
        get() = Skip(date, mealId)

    private fun batch(quantity: FoodSnapshotQuantity = grams(300.0)) =
        Batch(
            id = BatchId(),
            stashId = StashId(),
            snapshot = food("Salad", quantity, kilocaloriesPer100g = KCAL_PER_GRAM * 100),
            addedAt = Instant.parse("2026-01-10T16:00:00Z"),
        )

    private fun Batch.eat(entry: FoodDiaryEntryId, grams: Double): Batch {
        val taken = TakenFood(BatchAmount(grams = grams), addedAt)
        return batchDecider.decide(BatchCommand.SetTaken(entry, taken), this).fold(this) { b, e ->
            checkNotNull(b.apply(e))
        }
    }

    private fun Random.dateTime() =
        LocalDateTime(2026, nextInt(1..12), nextInt(1..28), nextInt(24), nextInt(60))

    /** A plan and up to three changes of it, decided as the app does. */
    private fun Random.usePlans(meals: AssumedMeals): UsePlans {
        val batchId = BatchId()
        var at = dateTime().toInstant(TimeZone.UTC)
        val addedAt = if (nextBoolean()) at else at - 60.days
        var plans: UsePlans = emptyList()
        repeat(nextInt(1..4)) {
            val suited = meals.mealPlan.meals.filter { nextBoolean() }.map { it.id }.toSet()
            val period =
                listOf(null, UsePeriod.OneMeal, UsePeriod.Days(nextInt(1..60)), UsePeriod.Months(3))
                    .random(this)
            val command =
                UsePlanCommand.SetPlan(
                    batchId,
                    addedAt,
                    at,
                    TimeZone.UTC,
                    UseChoice(period, suited),
                )
            plans = plans.decide(command).fold(plans, UsePlans::apply)
            // Sometimes back in time, as after travelling west.
            at += nextInt(-10..24 * 20).hours
        }
        return plans
    }

    /** Skips and undone skips, some of them made before the last changes of the plan. */
    private fun Random.skips(batch: Batch, usePlans: UsePlans, meals: AssumedMeals): Skips {
        var skips: Skips = emptySet()
        repeat(nextInt(0..12)) {
            val plansSoFar = usePlans.take(nextInt(1..usePlans.size))
            val portions = portions(batch, plansSoFar, meals, skips)
            val undone = skips.randomOrNull(this).takeIf { nextInt(4) == 0 }
            // The last portion is the one that has to leave its period.
            val skipped =
                listOfNotNull(portions.randomOrNull(this), portions.lastOrNull()).randomOrNull(this)
            skips = if (undone != null) skips - undone else skips + setOfNotNull(skipped?.skip)
        }
        return skips
    }

    private fun Random.mealPlan(): AssumedMeals {
        fun time() = LocalTime(nextInt(24), nextInt(60))
        val ranges = List(nextInt(1..5)) { meal("Meal $it", time(), time()) }
        val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
        if (nextBoolean()) return AssumedMeals(MealPlan(ranges))
        return AssumedMeals(MealPlan(ranges + snacks), snacks.takeIf { nextBoolean() })
    }

    private fun Random.quantity(): FoodSnapshotQuantity {
        val size = nextDouble(1.0, 1000.0)
        val count = nextInt(1..12) / 2.0
        return listOf(
                grams(size),
                FoodSnapshotQuantity.Volume(size.milliliters, null, null),
                FoodSnapshotQuantity.Package(count, null, size.grams.toAbsoluteQuantity()),
                FoodSnapshotQuantity.Serving(count, size.grams.toAbsoluteQuantity(), null),
            )
            .random(this)
    }

    private val MeasuredFoodSnapshot.kilocalories: Double
        get() = checkNotNull(measuredNutritionFacts.energy.value).kilocalories

    private companion object {
        const val KCAL_PER_GRAM = 2.5
    }
}
