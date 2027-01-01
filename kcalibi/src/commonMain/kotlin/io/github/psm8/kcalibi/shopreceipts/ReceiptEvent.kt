package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.Decider
import com.maksimowiczm.foodyou.common.event.DomainEvent
import io.github.psm8.kcalibi.assumedeating.firstRecentDay
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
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
 * @property needsConfirmation whether the user wanted to be asked about new receipts when it came.
 */
@Serializable
@SerialName("kcalibi.receipt-downloaded")
data class ReceiptDownloadedEvent(
    val receiptId: ReceiptId,
    val content: String,
    @Serializable(with = InstantComponentSerializer::class) val connectedAt: Instant? = null,
    val needsConfirmation: Boolean = false,
) : ReceiptEvent {
    /** Debug builds log every event, and the [content] is personal. */
    override fun toString() = "ReceiptDownloadedEvent(shop=${receiptId.shop})"
}

/**
 * The user is asked whether to add the food of these receipts.
 *
 * @property isCountedAsToday whether the food counts from the day of the answer, not from the day
 *   it was bought.
 */
@Serializable
@SerialName("kcalibi.receipts-offered")
data class ReceiptsOfferedEvent(
    val receiptIds: List<ReceiptId>,
    val isCountedAsToday: Boolean,
) : ReceiptEvent {
    override fun toString() = "ReceiptsOfferedEvent(receipts=${receiptIds.size})"
}

/** The food of the [chosen] offered receipts is added, and that of the [notChosen] never. */
@Serializable
@SerialName("kcalibi.offered-receipts-chosen")
data class OfferedReceiptsChosenEvent(
    val chosen: List<ReceiptId>,
    val notChosen: List<ReceiptId>,
    @Serializable(with = InstantComponentSerializer::class) val chosenAt: Instant,
) : ReceiptEvent {
    override fun toString() = "OfferedReceiptsChosenEvent(chosen=${chosen.size})"
}

/** What became of asking the user whether to add a receipt from before the shop was connected. */
sealed interface ReceiptOffer {
    /** Waits for the user. Stays until there is an answer, because closing the app is none. */
    data class Open(val isCountedAsToday: Boolean) : ReceiptOffer

    /** @property countedAsBoughtAt null when the date on the receipt counts. */
    data class Chosen(val countedAsBoughtAt: Instant?) : ReceiptOffer

    data object NotChosen : ReceiptOffer
}

/**
 * @property receipt null when the app cannot read it. It may after an update.
 * @property isNew whether it was bought after the shop was connected, so that its food is added by
 *   itself.
 * @property offer null when the user was not asked about it.
 * @property needsConfirmation whether the user confirms the lines of a new one before they are
 *   added. The answer to an offer is enough for the others.
 */
data class StoredReceipt(
    val id: ReceiptId,
    val receipt: Receipt?,
    val isNew: Boolean,
    val offer: ReceiptOffer? = null,
    val needsConfirmation: Boolean = false,
) {
    internal val isAdded: Boolean
        get() = isNew || offer is ReceiptOffer.Chosen

    /** From when its food counts. The day on the receipt is meant wherever the phone is. */
    internal fun countsFrom(receipt: Receipt): Instant =
        (offer as? ReceiptOffer.Chosen)?.countedAsBoughtAt
            ?: receipt.date.toInstant(TimeZone.currentSystemDefault())
}

internal fun List<StoredReceipt>.findLine(id: ReceiptLineId): Pair<StoredReceipt, ReceiptLine>? {
    val stored = find { it.id == id.receiptId } ?: return null
    return stored.receipt?.lines?.find { it.number == id.number }?.let { stored to it }
}

internal sealed interface ReceiptCommand {
    /** Stores each receipt once. */
    class Store(
        val id: ReceiptId,
        val content: String,
        val connectedAt: Instant?,
        val needsConfirmation: Boolean,
    ) : ReceiptCommand

    /** Leaves out receipts that were offered before. */
    data class Offer(val receiptIds: List<ReceiptId>, val isCountedAsToday: Boolean) :
        ReceiptCommand

    /** Leaves out receipts that are not offered or have an answer. */
    class Choose(val chosen: Set<ReceiptId>, val notChosen: Set<ReceiptId>, val at: Instant) :
        ReceiptCommand
}

/** The stored receipts. Their offer is null when there was none. */
private typealias ReceiptOffers = Map<ReceiptId, ReceiptOffer?>

private fun ReceiptOffers.decide(command: ReceiptCommand): List<ReceiptEvent> =
    when (command) {
        is ReceiptCommand.Store ->
            if (command.id in this) emptyList()
            else
                listOf(
                    ReceiptDownloadedEvent(
                        command.id,
                        command.content,
                        command.connectedAt,
                        command.needsConfirmation,
                    )
                )

        is ReceiptCommand.Offer -> {
            val new = command.receiptIds.filter { this[it] == null }
            if (new.isEmpty()) emptyList()
            else listOf(ReceiptsOfferedEvent(new, command.isCountedAsToday))
        }

        is ReceiptCommand.Choose -> {
            val chosen = command.chosen.filter { this[it] is ReceiptOffer.Open }
            val notChosen = command.notChosen.filter { this[it] is ReceiptOffer.Open }
            if (chosen.isEmpty() && notChosen.isEmpty()) emptyList()
            else listOf(OfferedReceiptsChosenEvent(chosen, notChosen, command.at))
        }
    }

private fun ReceiptOffers.apply(event: ReceiptEvent): ReceiptOffers =
    when (event) {
        is ReceiptDownloadedEvent -> this + (event.receiptId to null)
        is ReceiptsOfferedEvent ->
            this + event.receiptIds.associateWith { ReceiptOffer.Open(event.isCountedAsToday) }
        is OfferedReceiptsChosenEvent ->
            this +
                event.chosen.associateWith {
                    val isCountedAsToday = (this[it] as ReceiptOffer.Open).isCountedAsToday
                    ReceiptOffer.Chosen(event.chosenAt.takeIf { isCountedAsToday })
                } +
                event.notChosen.associateWith { ReceiptOffer.NotChosen }
    }

internal val receiptDecider =
    Decider<ReceiptCommand, ReceiptEvent, ReceiptOffers>(
        decide = { command, offers -> offers.decide(command) },
        evolve = { offers, event -> offers.apply(event) },
        initialState = emptyMap(),
    )

internal fun List<ReceiptEvent>.toStoredReceipts(): List<StoredReceipt> {
    val offers = fold(receiptDecider.initialState, receiptDecider.evolve)
    return filterIsInstance<ReceiptDownloadedEvent>().map { it.read(offers[it.receiptId]) }
}

private fun ReceiptDownloadedEvent.read(offer: ReceiptOffer?): StoredReceipt {
    val receipt =
        when (receiptId.shop) {
            Shop.Biedronka -> readBiedronkaReceipt(content)
        }
    val isNew =
        connectedAt != null &&
            receipt != null &&
            receipt.date.toInstant(SHOP_TIME_ZONE) > connectedAt
    return StoredReceipt(receiptId, receipt, isNew, offer, isNew && needsConfirmation)
}

/**
 * The receipts to ask the user about: those of the last 7 days, or without any the latest one. A
 * new one is left out, because its food is added by itself, but no old one takes its place.
 */
internal fun List<StoredReceipt>.toOffer(today: LocalDate): ReceiptCommand.Offer {
    val readable = mapNotNull { stored -> stored.receipt?.let { stored to it.date } }
    val recent = readable.filter { (_, date) -> date.date >= firstRecentDay(today) }
    val offered = recent.ifEmpty { listOfNotNull(readable.maxByOrNull { (_, date) -> date }) }
    return ReceiptCommand.Offer(
        offered.map { (stored, _) -> stored }.filterNot { it.isNew }.map { it.id },
        isCountedAsToday = recent.isEmpty(),
    )
}
