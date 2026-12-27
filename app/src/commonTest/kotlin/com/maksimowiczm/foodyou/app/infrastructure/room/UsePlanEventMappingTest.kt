package com.maksimowiczm.foodyou.app.infrastructure.room

import com.maksimowiczm.foodyou.stash.domain.BatchId
import io.github.psm8.kcalibi.assumedeating.UsePlanCreatedEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.Json

/** Stored names can never change, so they are spelled out here. */
class UsePlanEventMappingTest {
    @Test
    fun usePlanCreated_keepsStoredFormat() {
        val event =
            UsePlanCreatedEvent(
                batchId = BatchId(Uuid.parse("22222222-2222-2222-2222-222222222222")),
                start = LocalDateTime(2026, 1, 10, 17, 0),
            )

        val entity =
            DomainEventMapper.toRoomStoredEventEntity(
                event,
                "UsePlan",
                Uuid.random(),
                Clock.System.now(),
            )

        assertEquals(
            Json.parseToJsonElement(
                """
                {
                    "type": "kcalibi.use-plan-created",
                    "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                    "start": "2026-01-10T17:00"
                }
                """
            ),
            Json.parseToJsonElement(entity.payloadJson),
        )
        assertEquals(event, DomainEventMapper.toDomainEvent(entity))
    }
}
