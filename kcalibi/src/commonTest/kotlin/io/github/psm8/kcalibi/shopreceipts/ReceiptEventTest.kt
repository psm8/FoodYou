package io.github.psm8.kcalibi.shopreceipts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

class ReceiptEventTest {
    private val milk = receiptId("1")
    private val bread = receiptId("2")
    private val answeredAt = Instant.parse("2026-01-10T18:00:00Z")

    @Test
    fun store_sameReceiptTwice_keepsTheFirst() {
        val stored = decide(ReceiptCommand.Store(milk, "Milk", connectedAt = null))

        assertEquals(listOf<ReceiptEvent>(ReceiptDownloadedEvent(milk, "Milk")), stored)
        assertEquals(
            emptyList(),
            decide(ReceiptCommand.Store(milk, "Bread", connectedAt = null), stored),
        )
    }

    @Test
    fun offer_leavesOutWhatWasOfferedBefore_withOrWithoutAnAnswer() {
        val offered = listOf(ReceiptsOfferedEvent(listOf(milk), isCountedAsToday = true))
        val answers =
            listOf(
                emptyList(),
                listOf(OfferedReceiptsChosenEvent(listOf(milk), emptyList(), answeredAt)),
                listOf(OfferedReceiptsChosenEvent(emptyList(), listOf(milk), answeredAt)),
            )
        for (answer in answers) {
            assertEquals(
                listOf<ReceiptEvent>(ReceiptsOfferedEvent(listOf(bread), isCountedAsToday = false)),
                decide(
                    ReceiptCommand.Offer(listOf(milk, bread), isCountedAsToday = false),
                    offered + answer,
                ),
            )
        }
    }

    @Test
    fun choose_countsOnlyForReceiptsThatWaitForAnAnswer() {
        val offered = listOf(ReceiptsOfferedEvent(listOf(milk), isCountedAsToday = false))
        val choice = ReceiptCommand.Choose(setOf(milk, bread), emptySet(), answeredAt)

        val chosen = decide(choice, offered)

        assertEquals(
            listOf<ReceiptEvent>(OfferedReceiptsChosenEvent(listOf(milk), emptyList(), answeredAt)),
            chosen,
        )
        val otherChoice = ReceiptCommand.Choose(emptySet(), setOf(milk), answeredAt)
        assertEquals(emptyList(), decide(otherChoice, offered + chosen))

        val refused = offered + decide(otherChoice, offered)
        assertEquals(emptyList(), decide(choice, refused))
    }

    @Test
    fun askBeforeAdding_isFixedForAReceiptWhenItArrives() {
        val events =
            listOf(
                ReceiptDownloadedEvent(receiptId("before"), "Milk"),
                AskBeforeAddingChangedEvent(isOn = true),
                ReceiptDownloadedEvent(receiptId("while on"), "Milk"),
                AskBeforeAddingChangedEvent(isOn = false),
                ReceiptDownloadedEvent(receiptId("after"), "Milk"),
            )

        assertEquals(listOf("while on"), events.needingConfirmation())
    }

    @Test
    fun askBeforeAdding_turnsOffersThatWaitIntoQuestionsAboutTheirLines_forGood() {
        val numbers = listOf("chosen", "refused", "open", "offered later", "never offered")
        val asked =
            numbers.map { ReceiptDownloadedEvent(receiptId(it), "Milk") } +
                ReceiptsOfferedEvent(numbers.take(3).map(::receiptId), isCountedAsToday = false) +
                OfferedReceiptsChosenEvent(
                    listOf(receiptId("chosen")),
                    listOf(receiptId("refused")),
                    answeredAt,
                ) +
                AskBeforeAddingChangedEvent(isOn = true) +
                ReceiptsOfferedEvent(listOf(receiptId("offered later")), isCountedAsToday = false)

        assertEquals(listOf("open", "offered later"), asked.needingConfirmation())
        val off = asked + AskBeforeAddingChangedEvent(isOn = false)
        assertEquals(listOf("open", "offered later"), off.needingConfirmation())
    }

    @Test
    fun last7Days_startWithTheWholeDay7DaysAgo() {
        val stored =
            listOf(
                stored("1", LocalDateTime(2026, 1, 2, 23, 59)),
                stored("2", LocalDateTime(2026, 1, 3, 0, 0)),
                stored("3", LocalDateTime(2026, 1, 10, 9, 0)),
            )

        assertEquals(
            ReceiptCommand.Offer(listOf(receiptId("2"), receiptId("3")), isCountedAsToday = false),
            stored.toOffer(today),
        )
    }

    @Test
    fun nothingIn7Days_offersOnlyTheLatestReadableOneAsBoughtToday() {
        val stored =
            listOf(
                stored("1", LocalDateTime(2025, 12, 1, 9, 0)),
                stored("3", LocalDateTime(2025, 12, 9, 9, 0)),
                stored("2", LocalDateTime(2025, 12, 5, 9, 0)),
                StoredReceipt(receiptId("4"), receipt = null, isNew = false),
            )

        assertEquals(
            ReceiptCommand.Offer(listOf(receiptId("3")), isCountedAsToday = true),
            stored.toOffer(today),
        )
    }

    @Test
    fun newReceipt_isNotOfferedAndNoOldOneTakesItsPlace() {
        val old = stored("1", LocalDateTime(2025, 12, 1, 9, 0))
        for (date in listOf(LocalDateTime(2026, 1, 9, 9, 0), LocalDateTime(2025, 12, 20, 9, 0))) {
            val new = stored("2", date).copy(isNew = true)

            assertEquals(emptyList(), listOf(old, new).toOffer(today).receiptIds)
        }
    }

    @Test
    fun toString_doesNotShowTheReceipt_becauseDebugBuildsLogEvents() {
        val id = receiptId("4711")
        val events =
            listOf(
                ReceiptDownloadedEvent(id, "Milk"),
                ReceiptsOfferedEvent(listOf(id), isCountedAsToday = true),
                OfferedReceiptsChosenEvent(listOf(id), listOf(id), answeredAt),
            )

        assertEquals(emptyList(), events.filter { "4711" in "$it" })
        assertFalse("Milk" in events.first().toString())
    }

    private val today = LocalDate(2026, 1, 10)

    private fun decide(command: ReceiptCommand, history: List<ReceiptEvent> = emptyList()) =
        receiptDecider.decide(
            command,
            history.fold(receiptDecider.initialState, receiptDecider.evolve),
        )

    private fun List<ReceiptEvent>.needingConfirmation() =
        toStoredReceipts().filter { it.needsConfirmation }.map { it.id.number }

    private fun receiptId(number: String) = ReceiptId(Shop.Biedronka, number)

    private fun stored(number: String, date: LocalDateTime) =
        StoredReceipt(
            receiptId(number),
            Receipt(date, emptyList(), Money(0), Money(0)),
            isNew = false,
        )
}
