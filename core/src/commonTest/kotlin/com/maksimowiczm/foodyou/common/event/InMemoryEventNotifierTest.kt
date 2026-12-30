package com.maksimowiczm.foodyou.common.event

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

class InMemoryEventNotifierTest {
    @Test
    fun eventRightAfterSubscribing_isNotMissed() = runTest {
        val notifier = InMemoryEventNotifier()
        val handled = mutableListOf<DomainEvent>()
        val event = object : DomainEvent {}
        val handler =
            object : EventHandler<DomainEvent> {
                override suspend fun handle(event: DomainEvent) {
                    handled += event
                }
            }

        val _ = notifier.subscribe(backgroundScope, handler)
        notifier.notify(event)
        testScheduler.runCurrent()

        assertEquals<List<DomainEvent>>(listOf(event), handled)
    }
}
