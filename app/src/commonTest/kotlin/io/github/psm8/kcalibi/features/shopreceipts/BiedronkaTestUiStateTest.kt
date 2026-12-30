package io.github.psm8.kcalibi.features.shopreceipts

import io.github.psm8.kcalibi.shopreceipts.BiedronkaError
import io.github.psm8.kcalibi.shopreceipts.DownloadedReceipts
import io.github.psm8.kcalibi.shopreceipts.Money
import io.github.psm8.kcalibi.shopreceipts.Receipt
import kotlin.test.Test
import kotlin.test.assertEquals

class BiedronkaTestUiStateTest {
    private val receipt = Receipt("2026-01-01", emptyList(), Money(0), Money(0))
    private val shown =
        BiedronkaTestUiState(isDownloaded = true, receipts = listOf(receipt, receipt))

    @Test
    fun withDownloaded_errorBeforeTheFirstReceipt_keepsThoseShown() {
        val failed = DownloadedReceipts(emptyList(), 0, 0, BiedronkaError.NoConnection)

        assertEquals(shown, shown.withDownloaded(failed))
    }

    @Test
    fun withDownloaded_errorAfterSomeReceipts_showsThemAsIncomplete() {
        val partial = DownloadedReceipts(listOf(receipt), 0, 0, BiedronkaError.NoConnection)

        val state = shown.withDownloaded(partial)

        assertEquals(listOf(receipt) to true, state.receipts to state.isIncomplete)
    }
}
