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
        BiedronkaTestUiState(
            downloaded = DownloadedReceipts(listOf(receipt, receipt), 0, 0, null),
            notFood = setOf(LinePosition(0, 0)),
        )

    @Test
    fun withDownloaded_errorBeforeTheFirstReceipt_keepsReceiptsAndTicks() {
        val failed = DownloadedReceipts(emptyList(), 0, 2, BiedronkaError.HttpStatus(404))

        assertEquals(shown, shown.withDownloaded(failed))
    }

    @Test
    fun withDownloaded_errorAfterSomeReceipts_showsThemAllTicked() {
        val partial = DownloadedReceipts(listOf(receipt), 0, 0, BiedronkaError.NoConnection)

        assertEquals(BiedronkaTestUiState(downloaded = partial), shown.withDownloaded(partial))
    }
}
