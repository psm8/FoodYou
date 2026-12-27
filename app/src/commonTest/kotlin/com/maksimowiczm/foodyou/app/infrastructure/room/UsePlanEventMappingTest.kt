package com.maksimowiczm.foodyou.app.infrastructure.room

import com.maksimowiczm.foodyou.stash.domain.BatchId
import io.github.psm8.kcalibi.assumedeating.UsePlanCreatedEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json

/** Stored names can never change, so they are spelled out here. */
class UsePlanEventMappingTest {
    @Test
    fun usePlanCreated_keepsStoredFormat() {
        val event =
            UsePlanCreatedEvent(
                batchId = BatchId(Uuid.parse("22222222-2222-2222-2222-222222222222")),
                start = Instant.parse("2026-01-10T12:00:00Z"),
            )

        val entity =
            DomainEventMapper.toRoomStoredEventEntity(event, "UsePlan", Uuid.random(), event.start)

        assertEquals(
            Json.parseToJsonElement(
                """
                {
                    "type": "kcalibi.use-plan-created",
                    "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                    "start": {"epochSeconds": 1768046400}
                }
                """
            ),
            Json.parseToJsonElement(entity.payloadJson),
        )
        assertEquals(event, DomainEventMapper.toDomainEvent(entity))
    }
}
