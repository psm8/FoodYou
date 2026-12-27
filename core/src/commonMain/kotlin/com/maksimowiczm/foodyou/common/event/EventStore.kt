package com.maksimowiczm.foodyou.common.event

import com.maksimowiczm.foodyou.common.EventSink
import com.maksimowiczm.foodyou.common.EventSource
import kotlinx.coroutines.flow.Flow

interface EventStore : EventSource<DomainEvent>, EventSink<DomainEvent> {
    /** Stores the events of several streams in one go: all of them or, on failure, none. */
    suspend fun publishAll(eventsByStream: Map<String, List<DomainEvent>>)

    /**
     * Observes the events of several streams with one query. Streams without events are missing.
     */
    fun observeAll(streams: List<String>): Flow<Map<String, List<DomainEvent>>>

    override suspend fun publish(stream: String, events: Iterable<DomainEvent>) =
        publishAll(mapOf(stream to events.toList()))
}
