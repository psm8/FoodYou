package io.github.psm8.kcalibi.features.shopreceipts

import com.maksimowiczm.foodyou.app.infrastructure.room.DomainEventMapper
import io.github.psm8.kcalibi.shopreceipts.AskBeforeAddingChangedEvent
import io.github.psm8.kcalibi.shopreceipts.OfferedReceiptsChosenEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptDownloadedEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.ReceiptsOfferedEvent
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
        // A stored receipt can be without it.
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

    @Test
    fun receiptsOfferedAndChosen_keepStoredFormat() {
        val first = ReceiptId(Shop.Biedronka, "7")
        val second = ReceiptId(Shop.Biedronka, "8")

        assertStored(
            """
            {
                "type": "kcalibi.receipts-offered",
                "receiptIds": [
                    {"shop": "biedronka", "number": "7"},
                    {"shop": "biedronka", "number": "8"}
                ],
                "isCountedAsToday": false
            }
            """,
            ReceiptsOfferedEvent(listOf(first, second), isCountedAsToday = false),
        )
        assertStored(
            """
            {
                "type": "kcalibi.offered-receipts-chosen",
                "chosen": [{"shop": "biedronka", "number": "7"}],
                "notChosen": [{"shop": "biedronka", "number": "8"}],
                "chosenAt": {"epochSeconds": 1768068000}
            }
            """,
            OfferedReceiptsChosenEvent(
                chosen = listOf(first),
                notChosen = listOf(second),
                chosenAt = Instant.parse("2026-01-10T18:00:00Z"),
            ),
        )
    }

    @Test
    fun askBeforeAddingChanged_keepsStoredFormat() =
        assertStored(
            """{"type": "kcalibi.ask-before-adding-changed", "isOn": true}""",
            AskBeforeAddingChangedEvent(isOn = true),
        )

    private fun assertStored(json: String, event: ReceiptEvent) {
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
