package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import com.maksimowiczm.foodyou.mealplan.domain.isInside
import com.maksimowiczm.foodyou.mealplan.domain.mealAt
import io.github.psm8.kcalibi.stash.domain.Batch
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.random.nextInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

class LeftoverCheckTest {
    private val breakfast = meal("Breakfast", from = 7, until = 10)
    private val lunch = meal("Lunch", from = 12, until = 14)
    private val dinner = meal("Dinner", from = 16, until = 19)
    private val shelf = Shelf(AssumedMeals(MealPlan(listOf(breakfast, lunch, dinner))))

    @Test
    fun pancakes10AddedOnMonday4LeftOnWednesdayAt9_logs3And3AndAssumes4() {
        listOf(UsePeriod.OneMeal, UsePeriod.Days(3)).forEach { period ->
            val shelf = Shelf(shelf.meals)
            shelf.add(servings(10.0), "2026-01-05T08:00", period, breakfast)

            shelf.check("2026-01-07T09:00", servings(4.0))

            assertEquals(listOf(5 to breakfast to 150, 6 to breakfast to 150), shelf.logged())
            assertEquals(listOf(7 to breakfast to 200), shelf.assumed())
            assertEquals(listOf(3.0, 3.0), shelf.logged.map { it.food.quantity.servings })
        }
    }

    @Test
    fun soup500gCheckedInTheSameMeal_logs200gForItAndTheRestGoesToTheNext() {
        shelf.add(grams(500.0), "2026-01-05T17:00")

        shelf.check("2026-01-05T18:00", grams(300.0))

        assertEquals(listOf(5 to dinner to 200), shelf.logged())
        assertEquals(LocalDateTime.parse("2026-01-05T18:00"), shelf.logged.single().time)
        assertEquals(listOf(6 to breakfast to 300), shelf.assumed())
    }

    @Test
    fun sameSoupCheckedAgain_keepsTheRestInTheNextMealAndLogsOnlyWhatIsGoneSince() {
        shelf.add(grams(500.0), "2026-01-05T17:00")
        shelf.check("2026-01-05T18:00", grams(300.0))

        shelf.check("2026-01-05T18:10", grams(300.0))
        assertEquals(listOf(5 to dinner to 200), shelf.logged())
        assertEquals(listOf(6 to breakfast to 300), shelf.assumed())

        // Dinner has ended since the last check, although it got its food before that.
        shelf.check("2026-01-05T20:00", grams(200.0))
        assertEquals(listOf(5 to dinner to 200, 5 to dinner to 100), shelf.logged())
        assertEquals(listOf(6 to breakfast to 200), shelf.assumed())
    }

    @Test
    fun meatFor14DinnersCheckedOnDay11_keepsDaysOlderThan7AndSpreadsOverTheOthers() {
        shelf.add(grams(1400.0), "2026-01-05T10:00", UsePeriod.Days(14), dinner)

        shelf.check("2026-01-15T12:00", grams(440.0))

        assertEquals(
            (5..7).map { it to dinner to 100 } + (8..14).map { it to dinner to 94 },
            shelf.logged(),
        )
        assertEquals((15..18).map { it to dinner to 110 }, shelf.assumed())
    }

    @Test
    fun saladCounted10DaysAgoButStillThere_staysInThatMealAndCountsAgain() {
        shelf.add(grams(300.0), "2026-01-05T17:00")

        shelf.check("2026-01-15T17:00", FoodLeft.Everything)

        assertEquals(listOf(5 to dinner to 300), shelf.logged())
        assertEquals(listOf(15 to dinner to 300), shelf.assumed())
    }

    @Test
    fun olderCheese200gAndNewer300gWith250gLeft_usesUpTheOlderOne() {
        shelf.add(grams(200.0), "2026-01-05T17:00", UsePeriod.Days(7), breakfast)
        shelf.add(grams(300.0), "2026-01-06T17:00", UsePeriod.Days(7), dinner)

        shelf.check("2026-01-07T09:00", grams(250.0))

        assertEquals(listOf(0, 250), shelf.left())
        assertEquals(
            listOf(5 to breakfast to 100, 6 to breakfast to 100, 6 to dinner to 50),
            shelf.logged(),
        )
    }

    @Test
    fun moreLeftThanExpected_raisesTheNewestBatchAndKeepsLoggedFood() {
        shelf.add(grams(200.0), "2026-01-05T17:00")
        shelf.add(grams(300.0), "2026-01-06T17:00")
        shelf.eat(batch = 1, grams = 100.0)

        shelf.check("2026-01-07T09:00", grams(450.0))

        assertEquals(listOf(200, 250), shelf.left())
        assertEquals(emptyList(), shelf.logged())
        assertEquals(100.0, shelf.batches[1].batch.taken.values.single().amount.grams)
    }

    @Test
    fun nothingEaten_movesEverythingToTheCurrentMeal() {
        shelf.add(servings(1.0), "2026-01-05T17:00", UsePeriod.OneMeal, breakfast)

        shelf.check("2026-01-07T09:00", FoodLeft.Everything)

        assertEquals(emptyList(), shelf.logged())
        assertEquals(listOf(7 to breakfast to 50), shelf.assumed())
    }

    @Test
    fun allGone_logsAllOfItAndUsesUpTheBatch() {
        shelf.add(grams(300.0), "2026-01-06T08:00", UsePeriod.Days(3), breakfast, dinner)

        shelf.check("2026-01-07T09:00", FoodLeft.Nothing)

        assertEquals(listOf(6 to breakfast to 150, 6 to dinner to 150), shelf.logged())
        assertTrue(shelf.batches.single().batch.isClosed)
    }

    @Test
    fun saladThrownAway_logsNothing() {
        shelf.add(grams(300.0), "2026-01-05T12:30")
        shelf.check("2026-01-05T17:00", grams(100.0), isThrownAway = true)
        assertEquals(listOf(5 to dinner to 100), shelf.assumed())

        shelf.check("2026-01-05T17:00", FoodLeft.Nothing, isThrownAway = true)

        assertEquals(emptyList(), shelf.assumed())
        assertEquals(emptyList(), shelf.logged())
        assertTrue(shelf.batches.single().batch.isClosed)
    }

    @Test
    fun skippedMeal_getsNothingOfWhatIsGone() {
        shelf.add(servings(10.0), "2026-01-05T08:00", UsePeriod.Days(7), breakfast)
        shelf.skip(6 to breakfast)

        shelf.check("2026-01-07T09:00", servings(4.0))

        assertEquals(listOf(5 to breakfast to 300), shelf.logged())
    }

    @Test
    fun everyEndedMealSkipped_logsWhatIsGoneForTheCurrentMeal() {
        shelf.add(servings(10.0), "2026-01-05T08:00", UsePeriod.Days(4), breakfast)
        shelf.skip(5 to breakfast)
        shelf.skip(6 to breakfast)

        shelf.check("2026-01-07T09:00", servings(4.0))

        assertEquals(listOf(7 to breakfast to 300), shelf.logged())
        assertEquals(listOf(8 to breakfast to 200), shelf.assumed())
    }

    @Test
    fun saturdaysDinnerSkippedAndCheckedOnThursday_staysSkipped() {
        shelf.add(grams(700.0), "2026-01-05T10:00", UsePeriod.Days(7), dinner)
        shelf.skip(10 to dinner)

        shelf.check("2026-01-08T12:00", grams(400.0))

        assertEquals(
            listOf(8 to dinner to 100, 9 to dinner to 100, 11 to dinner to 200),
            shelf.assumed(),
        )
    }

    @Test
    fun checkedInTwoMealsOfOneDay_leavesNothingForEitherOfThem() {
        val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
        val shelf = Shelf(AssumedMeals(MealPlan(listOf(lunch, dinner, snacks))))
        shelf.add(grams(300.0), "2026-01-05T14:30")

        shelf.check("2026-01-05T15:00", grams(250.0))
        shelf.check("2026-01-05T17:00", grams(200.0))

        assertEquals(listOf(5 to snacks to 50, 5 to dinner to 50), shelf.logged())
        assertEquals(listOf(6 to lunch to 200), shelf.assumed())
    }

    @Test
    fun usePeriodOverWithFoodLeft_goesToTheNextSuitedMealOnly() {
        shelf.add(grams(600.0), "2026-01-05T06:00", UsePeriod.Days(2))

        shelf.check("2026-01-08T11:00", grams(300.0))

        // 10 meals have ended, also those after the period.
        assertEquals(List(10) { 30 }, shelf.logged().map { it.second })
        assertEquals(listOf(8 to lunch to 300), shelf.assumed())
    }

    @Test
    fun pancakesLoggedByHand_areNotLoggedAgain() {
        shelf.add(servings(10.0), "2026-01-05T08:00", UsePeriod.Days(7), breakfast)
        shelf.eat(batch = 0, grams = 100.0)

        shelf.check("2026-01-07T09:00", servings(4.0))

        assertEquals(listOf(5 to breakfast to 100, 6 to breakfast to 100), shelf.logged())
    }

    @Test
    fun foodWithoutAUsePlan_isLoggedForTheMealOfThatTime() {
        shelf.add(grams(200.0), "2026-01-01T08:00", period = null)

        shelf.check("2026-01-07T13:00", grams(150.0))

        assertEquals(listOf(7 to lunch to 50), shelf.logged())
        assertEquals(listOf(150), shelf.left())
        assertEquals(emptyList(), shelf.assumed())
    }

    @Test
    fun suitedMealsChangedInBetween_logsForTheMealsThatSuitedThen() {
        shelf.add(grams(900.0), "2026-01-05T06:00", UsePeriod.Days(9), breakfast)
        shelf.changePlan("2026-01-06T11:00", ChosenPlan(suitedMeals = setOf(dinner.id)))

        shelf.check("2026-01-07T11:00", grams(600.0))

        assertEquals(
            listOf(5 to breakfast to 100, 6 to breakfast to 100, 6 to dinner to 100),
            shelf.logged(),
        )
    }

    @Test
    fun pancakesBoughtAfterBreakfast_areLoggedForTheBreakfastTheyCountedIn() {
        shelf.add(servings(10.0), "2026-01-05T18:00", UsePeriod.OneMeal, breakfast)

        shelf.check("2026-01-05T19:30", servings(4.0))

        assertEquals(listOf(5 to breakfast to 300), shelf.logged())
        assertEquals(listOf(6 to breakfast to 200), shelf.assumed())
    }

    @Test
    fun meatForDinnerEatenAtLunch_isLoggedForLunchAndTheRestStaysForDinner() {
        shelf.add(grams(500.0), "2026-01-05T10:00", UsePeriod.OneMeal, dinner)

        shelf.check("2026-01-05T12:30", grams(300.0))

        assertEquals(listOf(5 to lunch to 200), shelf.logged())
        assertEquals(listOf(5 to dinner to 300), shelf.assumed())
    }

    @Test
    fun checkedDuringAMeal_theRestGoesToTheAllDayMealOnlyWhenItIsTheNextOne() {
        val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
        val meals = AssumedMeals(MealPlan(listOf(snacks, lunch, dinner)))

        val shelf = Shelf(meals)
        shelf.add(grams(200.0), "2026-01-05T12:30")

        shelf.check("2026-01-05T13:00", grams(150.0))
        assertEquals(listOf(5 to lunch to 50), shelf.logged())
        assertEquals(listOf(5 to dinner to 150), shelf.assumed())

        val evening = Shelf(meals)
        evening.add(grams(200.0), "2026-01-05T17:00")
        evening.check("2026-01-05T17:30", grams(150.0))
        assertEquals(listOf(5 to dinner to 50), evening.logged())
        assertEquals(listOf(5 to snacks to 150), evening.assumed())
    }

    @Test
    fun checkedDuringLunch_theRestGoesToADinnerUntilMidnightBeforeTheAllDayMeal() {
        val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
        val lateDinner = meal("Dinner", from = 18, until = 0)
        val shelf = Shelf(AssumedMeals(MealPlan(listOf(snacks, lunch, lateDinner))))
        shelf.add(grams(200.0), "2026-01-05T12:30")

        shelf.check("2026-01-05T13:00", grams(150.0))

        assertEquals(listOf(5 to lateDinner to 150), shelf.assumed())
    }

    @Test
    fun crispsForSnacksAllDay_areLoggedTodayAndTheRestGoesToTomorrow() {
        val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
        val shelf = Shelf(AssumedMeals(MealPlan(listOf(lunch, snacks)), otherFoodMeal = snacks))
        shelf.add(grams(200.0), "2026-01-05T13:00", UsePeriod.Days(3))

        shelf.check("2026-01-05T13:30", grams(150.0))

        assertEquals(listOf(5 to snacks to 50), shelf.logged())
        assertEquals(listOf(6 to snacks to 75, 7 to snacks to 75), shelf.assumed())
    }

    @Test
    fun randomChecksSkipsPlanChangesAndEntries_countAllFoodInTheRightMeals() {
        repeat(1000) { seed ->
            val random = Random(seed)
            val shelf = Shelf(random.mealPlan())
            var now = LocalDateTime(2026, random.nextInt(1..12), random.nextInt(1..28), 12, 0)
            var bought = 0.0
            var eatenByHand = 0.0
            var thrownAway = 0.0
            var raised = 0.0
            val loggedEarly = mutableSetOf<Pair<Int, Skip>>()

            fun left() = shelf.batches.sumOf { it.batch.leftGrams }
            fun logged() = shelf.logged.sumOf { it.food.grams }

            repeat(random.nextInt(1..3)) {
                val quantity = random.quantity()
                val suited = shelf.meals.mealPlan.meals.filter { random.nextInt(3) == 0 }
                now = now.plusMinutes(random.nextInt(0..3000))
                shelf.add(quantity, "$now", random.period(), *suited.toTypedArray())
                bought += food("Food", quantity).grams
            }

            repeat(random.nextInt(2..10)) {
                now = now.plusMinutes(random.nextInt(0..4 * 24 * 60))
                val index = shelf.batches.indices.random(random)
                val batch = shelf.batches[index]
                when (random.nextInt(6)) {
                    0 -> {
                        val suited = shelf.meals.mealPlan.meals.filter { random.nextBoolean() }
                        val choice = ChosenPlan(random.period(), suited.map { it.id }.toSet())
                        if (batch.usePlans.isNotEmpty()) shelf.changePlan("$now", choice, index)
                    }
                    1 -> {
                        val portions = shelf.portionsOf(batch)
                        val skipped = portions.randomOrNull(random) ?: return@repeat
                        shelf.skip(index, Skip(skipped.date, skipped.mealId))
                    }
                    2 -> {
                        if (batch.batch.isClosed) return@repeat
                        val grams = batch.batch.leftGrams * random.share()
                        shelf.eat(index, grams)
                        eatenByHand += grams
                    }
                    3 -> {
                        val before = shelf.portions()
                        val loggedBefore = shelf.logged.size
                        shelf.logSettledDays("$now")
                        val (old, recent) =
                            before.partition {
                                it.date < now.date.minus(7, DateTimeUnit.DAY)
                            }
                        assertSamePortions(recent, shelf.portions(), "seed $seed")
                        assertEquals(
                            old.map { Triple(it.date, it.mealId, it.food.quantity) },
                            shelf.logged.drop(loggedBefore).map {
                                Triple(it.time.date, it.mealId, it.food.quantity)
                            },
                            "seed $seed",
                        )
                    }
                    else -> {
                        val before = left()
                        if (before < 0.01) return@repeat
                        val loggedBefore = logged()
                        val isThrownAway = random.nextInt(4) == 0
                        val typed = before * random.share() * listOf(1.0, 1.0, 1.5).random(random)
                        val expected = shelf.batches.map { shelf.expectedMeals(it, now) }
                        val old = shelf.batches.map { shelf.oldPortions(it, now) }
                        val skips = shelf.batches.map { it.skips }

                        val amount = FoodLeft.Amount(grams(typed))
                        val checked = shelf.check("$now", amount, isThrownAway)

                        assertEquals(typed, left(), 0.01, "seed $seed")
                        val newlyLogged = logged() - loggedBefore
                        val oldGrams = old.flatten().sumOf { it.third }
                        val gone = (before - oldGrams - typed).coerceAtLeast(0.0)
                        if (isThrownAway) thrownAway += gone
                        val expectedLogged = oldGrams + if (isThrownAway) 0.0 else gone
                        assertEquals(expectedLogged, newlyLogged, 0.01, "seed $seed")
                        raised += (typed - (before - oldGrams)).coerceAtLeast(0.0)

                        checked.forEach { result ->
                            val i = shelf.batches.indexOfFirst { it.batch.id == result.batch.id }
                            val (older, recent) = result.eaten.partition { it.isOldAt(now) }
                            assertEquals(
                                old[i].map { it.first to it.second },
                                older.map { it.time.date to it.mealId },
                                "seed $seed",
                            )
                            if (recent.isNotEmpty())
                                assertEquals(
                                    expected[i],
                                    recent.map { it.time.date to it.mealId }.toSet(),
                                    "seed $seed",
                                )
                            assertEquals(
                                recent.size,
                                recent.distinctBy { it.time.date to it.mealId }.size,
                                "seed $seed",
                            )
                            assertAllEqual(recent.map { it.food.grams }, "seed $seed")
                            result.loggedMealId?.let { loggedEarly += i to Skip(now.date, it) }
                            val full = loggedEarly.filter { it.first == i }.map { it.second }
                            shelf.assertStartsAgain(i, now, skips[i], full, "seed $seed")
                        }
                    }
                }
                assertEquals(
                    bought + raised,
                    left() + logged() + eatenByHand + thrownAway,
                    0.01,
                    "seed $seed",
                )
                val planned = shelf.batches.filter { it.usePlans.isNotEmpty() }
                assertEquals(
                    planned.sumOf { it.batch.leftGrams },
                    shelf.portions().sumOf { it.food.grams },
                    0.01,
                    "seed $seed",
                )
            }
        }
    }

    /**
     * Works out by brute force which meals get what is gone: the ones that suited the food when
     * they ended, or the current one.
     */
    private fun Shelf.expectedMeals(
        assumed: AssumedBatch,
        now: LocalDateTime,
    ): Set<Pair<LocalDate, MealId>> {
        val plans = assumed.usePlans
        val all = meals.mealPlan.meals
        fun suited(plan: UsePlan) =
            all.filter { it.id in plan.suitedMeals }
                .ifEmpty { listOfNotNull(meals.otherFoodMeal).ifEmpty { all } }

        fun isOver(day: LocalDate, meal: Meal, at: LocalDateTime) =
            day < at.date || day == at.date && meal.end < at.time.toSecondOfDay()

        val current = meals.mealPlan.mealAt(now.time)
        val suitedNow = plans.lastOrNull()?.let(::suited).orEmpty()
        val currentMeal =
            suitedNow.find { it == current }
                ?: suitedNow.filter { it.lastsAt(now) }.minByOrNull { it.end }
                ?: current
        val fallback = setOf(now.date to currentMeal.id)
        val start = plans.firstOrNull()?.start ?: return fallback

        val ended = buildSet {
            var day = maxOf(start.date, now.date.minus(7, DateTimeUnit.DAY))
            while (day <= now.date) {
                for (meal in all) {
                    if (!isOver(day, meal, now)) continue
                    val plan = plans.lastOrNull { !isOver(day, meal, it.start) }
                    val countsFromPurchase =
                        plan == null &&
                            day == start.date &&
                            plans.first().isDayOfPurchase &&
                            meal == mealBoughtFor(start, suited(plans.first()))
                    if (countsFromPurchase || plan != null && meal in suited(plan))
                        add(day to meal.id)
                }
                day = day.plus(1, DateTimeUnit.DAY)
            }
        }
        val eaten = ended.filterNot { (date, mealId) -> Skip(date, mealId) in assumed.skips }
        return eaten.toSet().ifEmpty { fallback }
    }

    /** The meal that was over when the food was bought and counts nevertheless, if any. */
    private fun Shelf.mealBoughtFor(start: LocalDateTime, suited: List<Meal>): Meal? {
        val current = meals.mealPlan.mealAt(start.time)
        if (current in suited) return current
        return suited.sortedBy { it.end }.last().takeIf { it.end < start.time.toSecondOfDay() }
    }

    private fun Meal.lastsAt(at: LocalDateTime): Boolean =
        when (val window = timeWindow) {
            Meal.TimeWindow.AllDay -> true
            is Meal.TimeWindow.Range -> window.isInside(at.time)
        }

    /** Portions on days that are older than 7 days, as day, meal and grams. */
    private fun Shelf.oldPortions(assumed: AssumedBatch, now: LocalDateTime) =
        portionsOf(assumed)
            .filter { it.date < now.date.minus(7, DateTimeUnit.DAY) }
            .map { Triple(it.date, it.mealId, it.food.grams) }

    private fun EatenPortion.isOldAt(now: LocalDateTime) =
        time.date < now.date.minus(7, DateTimeUnit.DAY)

    /**
     * The rest goes to meals that are not over, not [skipped] and not [full], because a check
     * logged food for them already. It is spread evenly, and inside the period if it can. A skipped
     * meal leaves more for the later ones, or for one after the period.
     */
    private fun Shelf.assertStartsAgain(
        index: Int,
        now: LocalDateTime,
        skipped: Skips,
        full: List<Skip>,
        message: String,
    ) {
        fun isComing(date: LocalDate, mealId: MealId) =
            date > now.date || date == now.date && mealOf(mealId).end >= now.time.toSecondOfDay()

        val portions = portionsOf(batches[index])
        val plan = batches[index].usePlans.lastOrNull() ?: return
        portions.forEach {
            assertTrue(isComing(it.date, it.mealId), message)
            assertTrue(Skip(it.date, it.mealId) !in skipped + full, message)
        }

        val grams = portions.map { it.food.grams }
        val firstSkipped = skipped.filter { isComing(it.date, it.mealId) }.minOfOrNull { it.date }
        val unaffected = portions.filter { firstSkipped == null || it.date < firstSkipped }
        assertAllEqual(unaffected.map { it.food.grams }, message)
        assertTrue(grams.zipWithNext().all { (one, next) -> next > one - 0.01 }, message)

        val lastDay = plan.lastDay
        val inPeriod = if (firstSkipped == null) portions else portions.dropLast(1)
        if (portions.size > 1)
            assertTrue(lastDay != null && inPeriod.all { it.date <= lastDay }, message)
    }

    private fun assertAllEqual(grams: List<Double>, message: String) = grams.forEach {
        assertEquals(grams.first(), it, 0.01, message)
    }

    private val Batch.leftGrams: Double
        get() = snapshot.copy(quantity = amountLeft).grams

    private fun Random.share() = listOf(0.0, nextDouble(), nextDouble(), 1.0).random(this)

    private fun Random.period() =
        listOf(UsePeriod.OneMeal, UsePeriod.Days(nextInt(1..20)), UsePeriod.Months(1)).random(this)

    private fun LocalDateTime.plusMinutes(count: Int) =
        toInstant(TimeZone.UTC).plus(count.minutes).toLocalDateTime(TimeZone.UTC)

    private fun Shelf.check(at: String, left: FoodSnapshotQuantity, isThrownAway: Boolean = false) =
        check(at, FoodLeft.Amount(left), isThrownAway)

    /** Each logged portion as day to meal to grams. */
    private fun Shelf.logged() = logged.map {
        it.time.day to mealOf(it.mealId) to it.food.grams.roundToInt()
    }

    private fun Shelf.assumed() =
        portions().map {
            it.date.day to mealOf(it.mealId) to it.food.grams.roundToInt()
        }

    private fun Shelf.left() = batches.map { it.batch.leftGrams.roundToInt() }

    private val FoodSnapshotQuantity.servings: Double
        get() = (this as FoodSnapshotQuantity.Serving).servings
}
