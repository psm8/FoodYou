package io.github.psm8.kcalibi.shopreceipts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ReceiptEventTest {
    @Test
    fun store_sameReceiptTwice_keepsTheFirst() {
        val milk = ReceiptId(Shop.Biedronka, "1")
        val stored =
            receiptDecider.decide(StoreReceipt(milk, "Milk", connectedAt = null), emptySet())

        assertEquals(listOf<ReceiptEvent>(ReceiptDownloadedEvent(milk, "Milk")), stored)
        val state = stored.fold(receiptDecider.initialState, receiptDecider.evolve)
        assertEquals(
            emptyList(),
            receiptDecider.decide(StoreReceipt(milk, "Bread", connectedAt = null), state),
        )
    }

    @Test
    fun toString_doesNotShowTheReceipt_becauseDebugBuildsLogEvents() {
        val event = ReceiptDownloadedEvent(ReceiptId(Shop.Biedronka, "4711"), "Milk")

        assertFalse("Milk" in event.toString())
        assertFalse("4711" in event.toString())
    }
}
