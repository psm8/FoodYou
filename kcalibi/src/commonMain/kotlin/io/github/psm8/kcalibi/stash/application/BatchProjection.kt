package io.github.psm8.kcalibi.stash.application

import com.maksimowiczm.foodyou.common.EventSink
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.load
import io.github.psm8.kcalibi.stash.domain.BatchEvent
import io.github.psm8.kcalibi.stash.domain.BatchRepository
import io.github.psm8.kcalibi.stash.domain.toBatch

/**
 * Saves the batch as its whole stream describes it, not only the new events: the app can die
 * between storing events and updating the read model.
 */
internal class BatchProjection(
    private val eventStore: EventStore,
    private val repository: BatchRepository,
) : EventSink<DomainEvent> {
    override suspend fun publish(stream: String, events: Iterable<DomainEvent>) = refresh(stream)

    suspend fun refresh(stream: String) {
        eventStore.load<BatchEvent>(stream).toBatch()?.let { repository.save(it) }
    }
}
