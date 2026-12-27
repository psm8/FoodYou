package com.maksimowiczm.foodyou.stash

import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedCompositeFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchAmount
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.food
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.yield

internal val profile = ProfileId()

internal val breadFood = food("123", "Bread")

private fun food(barcode: String, name: String) =
    TrackedLeafFoodSnapshot(
        id = FoodSnapshotId.OpenFoodFacts(barcode),
        name = FoodName(fallback = name),
        brand = null,
        image = null,
        nutritionFacts = NutritionFacts(),
    )

internal fun weight(grams: Double) = FoodSnapshotQuantity.Weight(grams.grams, null, null)

/** An amount that a changed package or serving size leaves alone. */
internal fun inGrams(grams: Double) = BatchAmount(grams = grams)

/** Packages of 500 g. */
internal fun packages(count: Double) =
    FoodSnapshotQuantity.Package(count, null, 500.grams.toAbsoluteQuantity())

internal fun bread(quantity: FoodSnapshotQuantity) = MeasuredFoodSnapshot(breadFood, quantity)

internal fun bread(grams: Double) = bread(weight(grams))

internal fun cheese(grams: Double) = MeasuredFoodSnapshot(food("456", "Cheese"), weight(grams))

/** Two parts of bread and one of cheese. */
internal fun toast(quantity: FoodSnapshotQuantity) =
    recipe("Toast", quantity, bread(200.0), cheese(100.0))

internal fun toast(grams: Double) = toast(weight(grams))

/** Recipes with the same [name] are the same recipe. */
internal fun recipe(
    name: String,
    quantity: FoodSnapshotQuantity,
    vararg ingredients: MeasuredFoodSnapshot,
) =
    MeasuredFoodSnapshot(
        TrackedCompositeFoodSnapshot(
            id = FoodSnapshotId.UserRecipe(Uuid.fromLongs(0, name.hashCode().toLong())),
            name = FoodName(fallback = name),
            brand = null,
            image = null,
            components = ingredients.toList(),
        ),
        quantity,
    )

/** Servings of 300 g. */
internal fun servings(count: Double) =
    FoodSnapshotQuantity.Serving(count, 300.grams.toAbsoluteQuantity(), null)

internal class FakeBatchRepository : BatchRepository {
    private val batches = MutableStateFlow(emptyMap<BatchId, Batch>())

    override fun observeOpen(): Flow<List<Batch>> = batches.map { all ->
        all.values.filterNot { it.isClosed }.sortedBy { it.addedAt }
    }

    override suspend fun findUsedBy(diaryEntryId: FoodDiaryEntryId): List<Batch> =
        batches.value.values.filter { diaryEntryId in it.taken }

    override suspend fun findIn(stashId: StashId): List<Batch> =
        batches.value.values.filter { it.stashId == stashId }

    override suspend fun findOf(foodId: FoodSnapshotId.Tracked): List<Batch> =
        batches.value.values.filter { it.snapshot.id.food == foodId }

    override suspend fun save(batch: Batch) = batches.update { it + (batch.id to batch) }
}

internal class FakeEventStore : EventStore {
    private val events = MutableStateFlow(emptyList<Pair<String, DomainEvent>>())

    override suspend fun load(stream: String): Iterable<DomainEvent> {
        val loaded = events.value.ofStream(stream)
        // Suspends like the real store, so commands that are not serialized interleave.
        yield()
        return loaded
    }

    override fun observe(stream: String): Flow<Iterable<DomainEvent>> = events.map {
        it.ofStream(stream)
    }

    override fun observeAll(streams: List<String>) = error("Not used")

    /** The number of events in each write. */
    val storedAtOnce = mutableListOf<Int>()

    /** How many more writes go through before the app is killed. All when null. */
    var writesLeft: Int? = null

    override suspend fun publishAll(eventsByStream: Map<String, List<DomainEvent>>) {
        writesLeft?.let {
            check(it > 0) { "The app was killed" }
            writesLeft = it - 1
        }
        val added = eventsByStream.flatMap { (stream, events) -> events.map { stream to it } }
        storedAtOnce += added.size
        events.update { it + added }
    }

    private fun List<Pair<String, DomainEvent>>.ofStream(stream: String) = filter {
        it.first == stream
    }
        .map { it.second }
}
