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

/**
 * Whether the user confirms the lines of each receipt before its food is added. It counts for the
 * receipts that come after it, so turning it off adds none that waits.
 */
@Serializable
@SerialName("kcalibi.ask-before-adding-changed")
data class AskBeforeAddingChangedEvent(val isOn: Boolean) : ReceiptEvent

/** What became of asking the user whether to add a receipt from before the shop was connected. */
sealed interface ReceiptOffer {
    /**
     * Waits for the user. Stays until there is an answer, because closing the app is none, and for
     * good when the lines are confirmed instead.
     */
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
 * @property needsConfirmation whether each line waits until the user confirms it. An offered
 *   receipt is not asked about as a whole then.
 */
data class StoredReceipt(
    val id: ReceiptId,
    val receipt: Receipt?,
    val isNew: Boolean,
    val offer: ReceiptOffer? = null,
    val needsConfirmation: Boolean = false,
) {
    /** The offer that is answered for the whole receipt. */
    val openOffer: ReceiptOffer.Open?
        get() = (offer as? ReceiptOffer.Open)?.takeUnless { needsConfirmation }

    /** Whether to find the food of its lines, to add it or to ask about it. */
    internal val isLookedUp: Boolean
        get() =
            isNew || offer is ReceiptOffer.Chosen || offer is ReceiptOffer.Open && needsConfirmation

    /**
     * From when its food counts. The day on the receipt is meant wherever the phone is.
     *
     * @param answeredAt when the user confirmed the line.
     */
    internal fun countsFrom(receipt: Receipt, answeredAt: Instant): Instant =
        when (offer) {
            is ReceiptOffer.Open -> answeredAt.takeIf { offer.isCountedAsToday }
            is ReceiptOffer.Chosen -> offer.countedAsBoughtAt
            ReceiptOffer.NotChosen,
            null -> null
        } ?: receipt.date.toInstant(TimeZone.currentSystemDefault())
}

internal sealed interface ReceiptCommand {
    /** Stores each receipt once. */
    class Store(val id: ReceiptId, val content: String, val connectedAt: Instant?) : ReceiptCommand

    /** Leaves out receipts that were offered before. */
    data class Offer(val receiptIds: List<ReceiptId>, val isCountedAsToday: Boolean) :
        ReceiptCommand

    /** Leaves out receipts that are not offered or have an answer. */
    class Choose(val chosen: Set<ReceiptId>, val notChosen: Set<ReceiptId>, val at: Instant) :
        ReceiptCommand

    data class AskBeforeAdding(val isOn: Boolean) : ReceiptCommand
}

/**
 * @property offers of the stored receipts, null when there was none.
 * @property asksBeforeAdding the setting of the user.
 * @property toConfirm the receipts that came while it was on, or were still offered then.
 */
internal data class Receipts(
    val offers: Map<ReceiptId, ReceiptOffer?> = emptyMap(),
    val asksBeforeAdding: Boolean = false,
    val toConfirm: Set<ReceiptId> = emptySet(),
)

private fun Receipts.decide(command: ReceiptCommand): List<ReceiptEvent> =
    when (command) {
        is ReceiptCommand.Store ->
            if (command.id in offers) emptyList()
            else listOf(ReceiptDownloadedEvent(command.id, command.content, command.connectedAt))

        is ReceiptCommand.Offer -> {
            val new = command.receiptIds.filter { offers[it] == null }
            if (new.isEmpty()) emptyList()
            else listOf(ReceiptsOfferedEvent(new, command.isCountedAsToday))
        }

        is ReceiptCommand.Choose -> {
            val chosen = command.chosen.filter { offers[it] is ReceiptOffer.Open }
            val notChosen = command.notChosen.filter { offers[it] is ReceiptOffer.Open }
            if (chosen.isEmpty() && notChosen.isEmpty()) emptyList()
            else listOf(OfferedReceiptsChosenEvent(chosen, notChosen, command.at))
        }

        is ReceiptCommand.AskBeforeAdding ->
            if (command.isOn == asksBeforeAdding) emptyList()
            else listOf(AskBeforeAddingChangedEvent(command.isOn))
    }

private fun Receipts.apply(event: ReceiptEvent): Receipts =
    when (event) {
        is ReceiptDownloadedEvent ->
            copy(offers = offers + (event.receiptId to null)).withQuestions(listOf(event.receiptId))
        is ReceiptsOfferedEvent -> {
            val open = ReceiptOffer.Open(event.isCountedAsToday)
            copy(offers = offers + event.receiptIds.associateWith { open })
                .withQuestions(event.receiptIds)
        }
        is OfferedReceiptsChosenEvent ->
            copy(
                offers =
                    offers +
                        event.chosen.associateWith {
                            val isCountedAsToday =
                                (offers[it] as ReceiptOffer.Open).isCountedAsToday
                            ReceiptOffer.Chosen(event.chosenAt.takeIf { isCountedAsToday })
                        } +
                        event.notChosen.associateWith { ReceiptOffer.NotChosen }
            )
        is AskBeforeAddingChangedEvent ->
            copy(asksBeforeAdding = event.isOn)
                .withQuestions(offers.filterValues { it is ReceiptOffer.Open }.keys)
    }

private fun Receipts.withQuestions(receiptIds: Collection<ReceiptId>): Receipts =
    if (asksBeforeAdding) copy(toConfirm = toConfirm + receiptIds) else this

internal val receiptDecider =
    Decider<ReceiptCommand, ReceiptEvent, Receipts>(
        decide = { command, receipts -> receipts.decide(command) },
        evolve = { receipts, event -> receipts.apply(event) },
        initialState = Receipts(),
    )

internal fun List<ReceiptEvent>.toReceipts(): Receipts =
    fold(receiptDecider.initialState, receiptDecider.evolve)

internal fun List<ReceiptEvent>.toStoredReceipts(): List<StoredReceipt> {
    val receipts = toReceipts()
    return filterIsInstance<ReceiptDownloadedEvent>().map {
        val id = it.receiptId
        it.read(receipts.offers[id], needsConfirmation = id in receipts.toConfirm)
    }
}

private fun ReceiptDownloadedEvent.read(
    offer: ReceiptOffer?,
    needsConfirmation: Boolean,
): StoredReceipt {
    val receipt =
        when (receiptId.shop) {
            Shop.Biedronka -> readBiedronkaReceipt(content)
        }
    val isNew =
        connectedAt != null &&
            receipt != null &&
            receipt.date.toInstant(SHOP_TIME_ZONE) > connectedAt
    return StoredReceipt(receiptId, receipt, isNew, offer, needsConfirmation)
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
