package com.maksimowiczm.foodyou.stash

import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.yield

internal val profile = ProfileId()

internal val breadFood = food("123", "Bread")

internal val cheeseFood = food("456", "Cheese")

private fun food(barcode: String, name: String) =
    TrackedLeafFoodSnapshot(
        id = FoodSnapshotId.OpenFoodFacts(barcode),
        name = FoodName(fallback = name),
        brand = null,
        image = null,
        nutritionFacts = NutritionFacts(),
    )

internal fun weight(grams: Double) = FoodSnapshotQuantity.Weight(grams.grams, null, null)

internal fun packages(count: Double, size: Double = 500.0) =
    FoodSnapshotQuantity.Package(count, null, size.grams.toAbsoluteQuantity())

internal fun bread(quantity: FoodSnapshotQuantity) = MeasuredFoodSnapshot(breadFood, quantity)

internal fun bread(grams: Double) = bread(weight(grams))

internal fun cheese(grams: Double) = MeasuredFoodSnapshot(cheeseFood, weight(grams))

internal class FakeBatchRepository : BatchRepository {
    private val batches = MutableStateFlow(emptyMap<BatchId, Batch>())

    override fun observeOpen(): Flow<List<Batch>> = batches.map { all ->
        all.values.filterNot { it.isArchived }.sortedBy { it.addedAt }
    }

    override suspend fun find(id: BatchId): Batch? = batches.value[id]

    override suspend fun findUsedBy(diaryEntryId: FoodDiaryEntryId): List<Batch> =
        batches.value.values.filter { diaryEntryId in it.taken }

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

    /** The number of events in each write. */
    val storedAtOnce = mutableListOf<Int>()

    override suspend fun publishAll(eventsByStream: Map<String, List<DomainEvent>>) {
        val added = eventsByStream.flatMap { (stream, events) -> events.map { stream to it } }
        storedAtOnce += added.size
        events.update { it + added }
    }

    private fun List<Pair<String, DomainEvent>>.ofStream(stream: String) = filter {
        it.first == stream
    }
        .map { it.second }
}
