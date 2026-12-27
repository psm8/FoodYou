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
import kotlin.random.Random
import kotlin.random.nextInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class AssumedPortionTest {
    private val warsaw = TimeZone.of("Europe/Warsaw")
    private val breakfast = meal("Breakfast", from = 7, until = 9)
    private val dinner = meal("Dinner", from = 16, until = 18)
    private val nightSnack = meal("Night snack", from = 22, until = 2)
    private val mealPlan = MealPlan(listOf(breakfast, dinner, nightSnack))

    @Test
    fun salad300gAddedAt17_isAssumedForDinnerThatDay() {
        val salad = batch(at("2026-01-10T17:00"))

        assertEquals(
            listOf(AssumedPortion(salad.id, salad.snapshot, LocalDate(2026, 1, 10), dinner.id)),
            portions(salad),
        )
    }

    @Test
    fun addedAt12BetweenMeals_isAssumedForTheNearestOne() {
        assertMeal(breakfast, LocalDate(2026, 1, 10), at("2026-01-10T12:00"))
        assertMeal(dinner, LocalDate(2026, 1, 10), at("2026-01-10T13:00"))
    }

    @Test
    fun addedAroundMidnight_countsOnTheDayItWasAdded() {
        assertMeal(nightSnack, LocalDate(2026, 1, 10), at("2026-01-10T23:59"))
        // The meal that began the evening before, as for food logged at that time.
        assertMeal(nightSnack, LocalDate(2026, 1, 11), at("2026-01-11T00:00"))
        assertMeal(nightSnack, LocalDate(2026, 1, 11), at("2026-01-11T01:30"))
    }

    @Test
    fun addedAroundTheChangeToSummerTime_usesTheTimeOnTheClock() {
        // 02:00 became 03:00 on this day, at 01:00 UTC.
        val before = meal("Before", LocalTime(1, 0), LocalTime(1, 59))
        val skipped = meal("Skipped", LocalTime(2, 0), LocalTime(2, 59))
        val after = meal("After", LocalTime(3, 0), LocalTime(4, 0))
        val meals = MealPlan(listOf(before, skipped, after))
        val day = LocalDate(2026, 3, 29)

        assertMeal(before, day, Instant.parse("2026-03-29T00:59:00Z"), meals)
        assertMeal(after, day, Instant.parse("2026-03-29T01:00:00Z"), meals)
    }

    @Test
    fun randomPurchasesAndEntries_portionsAndLoggedFoodAddUpToWhatWasBought() {
        repeat(500) { seed ->
            val random = Random(seed)
            val meals = random.mealPlan()
            var batch = batch(random.instant(), random.quantity())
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

            val portions = portions(batch, meals)
            val assumed = portions.sumOf { it.food.grams }
            assertEquals(bought, assumed + logged.values.sum(), 0.01, "seed $seed")
            assertEquals(
                batch.snapshot.kilocalories,
                portions.sumOf { it.food.kilocalories } + logged.values.sum() * KCAL_PER_GRAM,
                0.1,
                "seed $seed",
            )
            assertTrue(portions.all { it.mealId in meals.meals.map(Meal::id) }, "seed $seed")
        }
    }

    private fun at(time: String) = LocalDateTime.parse(time).toInstant(warsaw)

    private fun assertMeal(
        meal: Meal,
        date: LocalDate,
        addedAt: Instant,
        meals: MealPlan = mealPlan,
    ) {
        val portion = portions(batch(addedAt), meals).single()
        assertEquals(meal.id to date, portion.mealId to portion.date)
    }

    private fun portions(batch: Batch, meals: MealPlan = mealPlan) =
        assumedPortions(batch, UsePlan(start = batch.addedAt), meals, warsaw)

    private fun batch(addedAt: Instant, quantity: FoodSnapshotQuantity = grams(300.0)) =
        Batch(
            id = BatchId(),
            stashId = StashId(),
            snapshot = food("Salad", quantity, kilocaloriesPer100g = KCAL_PER_GRAM * 100),
            addedAt = addedAt,
        )

    private fun Batch.eat(entry: FoodDiaryEntryId, grams: Double): Batch {
        val taken = TakenFood(BatchAmount(grams = grams), addedAt)
        return batchDecider.decide(BatchCommand.SetTaken(entry, taken), this).fold(this) { b, e ->
            checkNotNull(b.apply(e))
        }
    }

    private fun Random.instant() =
        Instant.parse("2026-01-01T00:00:00Z") + nextInt(0 until 365 * 24 * 60).minutes

    private fun Random.mealPlan(): MealPlan {
        fun time() = LocalTime(nextInt(24), nextInt(60))
        val ranges = List(nextInt(1..5)) { meal("Meal $it", time(), time()) }
        val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
        return MealPlan(if (nextBoolean()) ranges + snacks else ranges)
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
