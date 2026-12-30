package io.github.psm8.kcalibi.features.shopreceipts

import com.maksimowiczm.foodyou.app.infrastructure.room.DomainEventMapper
import io.github.psm8.kcalibi.shopreceipts.ReceiptDownloadedEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.Shop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json

/** Stored names can never change, so they are spelled out here. */
class ReceiptEventMappingTest {
    @Test
    fun receiptDownloaded_keepsStoredFormatAndTheContentUnchanged() {
        val id = ReceiptId(Shop.Biedronka, "7")
        val content = "{\"a\":  \"ś\\n\",\n \"b\": 1.50}"

        assertStored(
            """
            {
                "type": "kcalibi.receipt-downloaded",
                "receiptId": {"shop": "biedronka", "number": "7"},
                "content": "{\"a\":  \"ś\\n\",\n \"b\": 1.50}",
                "connectedAt": {"epochSeconds": 1768068000}
            }
            """,
            ReceiptDownloadedEvent(id, content, Instant.parse("2026-01-10T18:00:00Z")),
        )
        // As stored before the app added food.
        assertStored(
            """
            {
                "type": "kcalibi.receipt-downloaded",
                "receiptId": {"shop": "biedronka", "number": "7"},
                "content": "{\"a\":  \"ś\\n\",\n \"b\": 1.50}"
            }
            """,
            ReceiptDownloadedEvent(id, content),
        )
    }

    private fun assertStored(json: String, event: ReceiptDownloadedEvent) {
        val entity =
            DomainEventMapper.toRoomStoredEventEntity(
                event = event,
                stream = "stream",
                dbId = Uuid.random(),
                persistedAtTimestamp = Instant.fromEpochMilliseconds(0),
            )

        assertEquals(
            Json.parseToJsonElement(json),
            Json.parseToJsonElement(entity.payloadJson),
        )
        assertEquals(event, DomainEventMapper.toDomainEvent(entity))
    }
}
