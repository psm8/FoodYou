package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.common.event.DomainEvent
import kotlin.time.Instant
import kotlinx.datetime.toInstant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.InstantComponentSerializer

/** Stored under fixed names, like the events. See ADR-0003. */
@Serializable
enum class Shop {
    @SerialName("biedronka") Biedronka
}

/** @property number unique only within the [shop]. */
@Serializable data class ReceiptId(val shop: Shop, val number: String)

/** Stored under a fixed name, so that the classes can be renamed and moved. See ADR-0003. */
@Serializable sealed interface ReceiptEvent : DomainEvent

/**
 * @property content exactly what the shop sent, so that a corrected reader can read it again.
 * @property connectedAt since when the shop was connected. When it is null, the food is never added
 *   by itself.
 */
@Serializable
@SerialName("kcalibi.receipt-downloaded")
data class ReceiptDownloadedEvent(
    val receiptId: ReceiptId,
    val content: String,
    @Serializable(with = InstantComponentSerializer::class) val connectedAt: Instant? = null,
) : ReceiptEvent {
    /** Debug builds log every event, and the [content] is personal. */
    override fun toString() = "ReceiptDownloadedEvent(shop=${receiptId.shop})"
}

/**
 * @property receipt null when the app cannot read it. It may after an update.
 * @property isNew whether it was bought after the shop was connected, so that its food is added by
 *   itself.
 */
data class StoredReceipt(val id: ReceiptId, val receipt: Receipt?, val isNew: Boolean)

internal fun List<StoredReceipt>.findLine(id: ReceiptLineId): Pair<StoredReceipt, ReceiptLine>? {
    val stored = find { it.id == id.receiptId } ?: return null
    return stored.receipt?.lines?.find { it.number == id.number }?.let { stored to it }
}

internal class StoreReceipt(val id: ReceiptId, val content: String, val connectedAt: Instant?)

/** Stores each receipt once. */
internal val receiptDecider =
    Decider<StoreReceipt, ReceiptEvent, Set<ReceiptId>>(
        decide = { command, stored ->
            if (command.id in stored) emptyList()
            else listOf(ReceiptDownloadedEvent(command.id, command.content, command.connectedAt))
        },
        evolve = { stored, event ->
            when (event) {
                is ReceiptDownloadedEvent -> stored + event.receiptId
            }
        },
        initialState = emptySet(),
    )

internal fun ReceiptDownloadedEvent.read(): StoredReceipt {
    val receipt =
        when (receiptId.shop) {
            Shop.Biedronka -> readBiedronkaReceipt(content)
        }
    val isNew =
        connectedAt != null &&
            receipt != null &&
            receipt.date.toInstant(SHOP_TIME_ZONE) > connectedAt
    return StoredReceipt(receiptId, receipt, isNew)
}
