package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.common.event.DomainEvent
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Stored under fixed names, like the events. See ADR-0003. */
@Serializable
enum class Shop {
    @SerialName("biedronka") Biedronka
}

/** @property number unique only within the [shop]. */
@Serializable data class ReceiptId(val shop: Shop, val number: String)

/** Stored under a fixed name, so that the classes can be renamed and moved. See ADR-0003. */
@Serializable sealed interface ReceiptEvent : DomainEvent

/** @property content exactly what the shop sent, so that a corrected reader can read it again. */
@Serializable
@SerialName("kcalibi.receipt-downloaded")
data class ReceiptDownloadedEvent(val receiptId: ReceiptId, val content: String) : ReceiptEvent {
    /** Debug builds log every event, and the [content] is personal. */
    override fun toString() = "ReceiptDownloadedEvent(shop=${receiptId.shop})"
}

/** @property receipt null when the app cannot read it. It may after an update. */
data class StoredReceipt(val id: ReceiptId, val receipt: Receipt?)

internal class StoreReceipt(val id: ReceiptId, val content: String)

/** Stores each receipt once. */
internal val receiptDecider =
    Decider<StoreReceipt, ReceiptEvent, Set<ReceiptId>>(
        decide = { command, stored ->
            if (command.id in stored) emptyList()
            else listOf(ReceiptDownloadedEvent(command.id, command.content))
        },
        evolve = { stored, event ->
            when (event) {
                is ReceiptDownloadedEvent -> stored + event.receiptId
            }
        },
        initialState = emptySet(),
    )

internal fun ReceiptDownloadedEvent.read() =
    StoredReceipt(
        id = receiptId,
        receipt =
            when (receiptId.shop) {
                Shop.Biedronka -> readBiedronkaReceipt(content)
            },
    )
