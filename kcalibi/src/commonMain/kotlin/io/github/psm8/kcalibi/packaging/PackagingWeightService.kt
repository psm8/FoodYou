package io.github.psm8.kcalibi.packaging

import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.StreamCommand
import com.maksimowiczm.foodyou.common.event.asEventSink
import com.maksimowiczm.foodyou.common.event.asHandler
import com.maksimowiczm.foodyou.common.event.forStream
import com.maksimowiczm.foodyou.common.observe
import com.maksimowiczm.foodyou.common.plus
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private const val STREAM = "PackagingWeights"

class PackagingWeightService(private val eventStore: EventStore, eventNotifier: EventNotifier) {
    private val commandHandler =
        packagingWeightsDecider.asHandler(eventStore, eventStore + eventNotifier.asEventSink())

    /** A weight must not be lost because the user left the screen right after confirming it. */
    suspend fun set(weight: PackagingWeight) =
        withContext(NonCancellable) {
            val _ = commandHandler(STREAM, SetPackagingWeights(listOf(weight)))
        }

    fun observe(): Flow<PackagingWeights> =
        eventStore
            .observe<PackagingWeightEvent>(STREAM)
            .map { events ->
                events.fold(PackagingWeights()) { weights, event -> weights.changedBy(event) }
            }
            .distinctUntilChanged()
}

/** To store the [weights] in one write with something else. */
internal fun storePackagingWeights(weights: List<PackagingWeight>): StreamCommand =
    packagingWeightsDecider.forStream(STREAM, SetPackagingWeights(weights))
