package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutrientValue.Companion.toNutrientValue
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedCompositeFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.kilocalories
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCreatedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchAmount
import com.maksimowiczm.foodyou.stash.domain.BatchCommand
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.TakenFood
import com.maksimowiczm.foodyou.stash.domain.apply
import com.maksimowiczm.foodyou.stash.domain.batchDecider
import kotlin.random.Random
import kotlin.random.nextInt
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

internal fun meal(name: String, start: LocalTime, end: LocalTime) =
    Meal(name = name, timeWindow = Meal.TimeWindow.Range(start, end))

internal fun meal(name: String, from: Int, until: Int) =
    meal(name, LocalTime(from, 0), LocalTime(until, 0))

internal fun grams(amount: Double) = FoodSnapshotQuantity.Weight(amount.grams, null, null)

/** Servings of 50 g. */
internal fun servings(count: Double) =
    FoodSnapshotQuantity.Serving(count, 50.grams.toAbsoluteQuantity(), null)

/** Foods with the same [name] are the same food. */
internal fun food(
    name: String,
    quantity: FoodSnapshotQuantity,
    kilocaloriesPer100g: Double = 100.0,
) =
    MeasuredFoodSnapshot(
        TrackedLeafFoodSnapshot(
            id = FoodSnapshotId.OpenFoodFacts(name),
            name = FoodName(fallback = name),
            brand = null,
            image = null,
            nutritionFacts =
                NutritionFacts(energy = kilocaloriesPer100g.kilocalories.toNutrientValue()),
        ),
        quantity,
    )

internal fun recipe(quantity: FoodSnapshotQuantity, vararg ingredients: MeasuredFoodSnapshot) =
    MeasuredFoodSnapshot(
        TrackedCompositeFoodSnapshot(
            id = FoodSnapshotId.UserRecipe(Uuid.random()),
            name = FoodName(fallback = "Recipe"),
            brand = null,
            image = null,
            components = ingredients.toList(),
        ),
        quantity,
    )

internal val MeasuredFoodSnapshot.grams: Double
    get() = quantity.absoluteQuantity.forceWeight().grams

internal val MeasuredFoodSnapshot.kilocalories: Double
    get() = checkNotNull(measuredNutritionFacts.energy.value).kilocalories

/** The day of the month the entry is on, where the device is. */
internal val FoodDiaryEntryCreatedEntryEvent.day: Int
    get() = entryTimestamp.toLocalDateTime(TimeZone.currentSystemDefault()).day

/** This time on the clock, where the device is. */
internal fun instant(time: String): Instant =
    LocalDateTime.parse(time).toInstant(TimeZone.currentSystemDefault())

/** A clock that shows what [time] returns. */
internal fun testClock(time: () -> Instant): Clock =
    object : Clock {
        override fun now() = time()
    }

/** In seconds of the day. A meal that lasts all day or runs past midnight ends at midnight. */
internal val Meal.end: Int
    get() {
        val window = timeWindow
        return if (window is Meal.TimeWindow.Range && window.start <= window.end)
            window.end.toSecondOfDay()
        else 24 * 60 * 60
    }

internal fun Batch.after(command: BatchCommand): Batch =
    batchDecider.decide(command, this).fold(this) { batch, event ->
        checkNotNull(batch.apply(event))
    }

internal fun Batch.eat(entry: FoodDiaryEntryId, grams: Double): Batch =
    after(BatchCommand.SetTaken(entry, TakenFood(BatchAmount(grams = grams), addedAt)))

internal fun Random.mealPlan(): AssumedMeals {
    fun time() = LocalTime(nextInt(24), nextInt(60))
    val ranges = List(nextInt(1..5)) { meal("Meal $it", time(), time()) }
    val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
    if (nextBoolean()) return AssumedMeals(MealPlan(ranges))
    return AssumedMeals(MealPlan(ranges + snacks), snacks.takeIf { nextBoolean() })
}

internal fun Random.quantity(): FoodSnapshotQuantity {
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

internal class FakeBatchRepository : BatchRepository {
    private val batches = MutableStateFlow(emptyMap<BatchId, Batch>())

    override fun observeOpen(): Flow<List<Batch>> = batches.map { all ->
        all.values.filterNot { it.isClosed }.sortedBy { it.addedAt }
    }

    override suspend fun findUsedBy(diaryEntryId: FoodDiaryEntryId): List<Batch> =
        batches.value.values.filter { diaryEntryId in it.taken }

    override suspend fun findIn(stashId: StashId) = error("Not used")

    override suspend fun findOf(foodId: FoodSnapshotId.Tracked) = error("Not used")

    override suspend fun save(batch: Batch) = batches.update { it + (batch.id to batch) }
}

internal class FakeEventStore : EventStore {
    private val events = MutableStateFlow(emptyList<Pair<String, DomainEvent>>())

    /** The events of each write. */
    val writes = mutableListOf<List<DomainEvent>>()

    /** Kills the app right after the next write, before anything hears of it. */
    var isKilledAfterWrite = false

    /** Makes writes fail before anything is stored. */
    var isWriteFailing = false

    override suspend fun load(stream: String): Iterable<DomainEvent> = events.value.ofStream(stream)

    override fun observe(stream: String): Flow<Iterable<DomainEvent>> = events.map {
        it.ofStream(stream)
    }

    override fun observeAll(streams: List<String>): Flow<Map<String, List<DomainEvent>>> =
        events.map { stored ->
            stored.filter { it.first in streams }.groupBy({ it.first }, { it.second })
        }

    override suspend fun publishAll(eventsByStream: Map<String, List<DomainEvent>>) {
        check(!isWriteFailing) { "The disk is full" }
        writes += eventsByStream.values.flatten()
        events.update { it + eventsByStream.flatMap { (stream, new) -> new.map { stream to it } } }
        if (isKilledAfterWrite) {
            isKilledAfterWrite = false
            error("The app was killed")
        }
    }

    private fun List<Pair<String, DomainEvent>>.ofStream(stream: String) = filter {
        it.first == stream
    }
        .map { it.second }
}
