package com.maksimowiczm.foodyou.common.event

import com.maksimowiczm.foodyou.common.EventSink
import com.maksimowiczm.foodyou.common.EventSource

interface EventStore : EventSource<DomainEvent>, EventSink<DomainEvent> {
    /** Stores the events of several streams in one go: all of them or, on failure, none. */
    suspend fun publishAll(eventsByStream: Map<String, List<DomainEvent>>)

    override suspend fun publish(stream: String, events: Iterable<DomainEvent>) =
        publishAll(mapOf(stream to events.toList()))
}
