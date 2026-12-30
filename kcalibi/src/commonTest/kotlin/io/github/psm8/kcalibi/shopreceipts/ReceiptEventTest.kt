package io.github.psm8.kcalibi.shopreceipts

import kotlin.test.Test
import kotlin.test.assertFalse

class ReceiptEventTest {
    @Test
    fun toString_doesNotShowTheReceipt_becauseDebugBuildsLogEvents() {
        val event = ReceiptDownloadedEvent(ReceiptId(Shop.Biedronka, "4711"), "Milk")

        assertFalse("Milk" in event.toString())
        assertFalse("4711" in event.toString())
    }
}
