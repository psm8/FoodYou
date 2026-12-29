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
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.StashId
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalTime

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

    override suspend fun load(stream: String): Iterable<DomainEvent> = events.value.ofStream(stream)

    override fun observe(stream: String): Flow<Iterable<DomainEvent>> = events.map {
        it.ofStream(stream)
    }

    override fun observeAll(streams: List<String>): Flow<Map<String, List<DomainEvent>>> =
        events.map { stored ->
            stored.filter { it.first in streams }.groupBy({ it.first }, { it.second })
        }

    override suspend fun publishAll(eventsByStream: Map<String, List<DomainEvent>>) {
        writes += eventsByStream.values.flatten()
        events.update { it + eventsByStream.flatMap { (stream, new) -> new.map { stream to it } } }
    }

    private fun List<Pair<String, DomainEvent>>.ofStream(stream: String) = filter {
        it.first == stream
    }
        .map { it.second }
}
