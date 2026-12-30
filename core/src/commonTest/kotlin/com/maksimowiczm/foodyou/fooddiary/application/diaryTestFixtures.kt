package com.maksimowiczm.foodyou.fooddiary.application

import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventStore
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.yield

internal val profile = ProfileId()

internal val monday = Instant.parse("2026-01-05T12:00:00Z")

internal fun cheese(grams: Double) =
    MeasuredFoodSnapshot(
        TrackedLeafFoodSnapshot(
            id = FoodSnapshotId.OpenFoodFacts("456"),
            name = FoodName(fallback = "Cheese"),
            brand = null,
            image = null,
            nutritionFacts = NutritionFacts(),
        ),
        FoodSnapshotQuantity.Weight(grams.grams, null, null),
    )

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

    override suspend fun publishAll(eventsByStream: Map<String, List<DomainEvent>>) {
        val added = eventsByStream.flatMap { (stream, events) -> events.map { stream to it } }
        events.update { it + added }
    }

    private fun List<Pair<String, DomainEvent>>.ofStream(stream: String) = filter {
        it.first == stream
    }
        .map { it.second }
}
