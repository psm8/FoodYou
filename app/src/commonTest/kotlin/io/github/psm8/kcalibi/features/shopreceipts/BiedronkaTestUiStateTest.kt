package io.github.psm8.kcalibi.features.shopreceipts

import io.github.psm8.kcalibi.shopreceipts.Barcode
import io.github.psm8.kcalibi.shopreceipts.BarcodeCount
import io.github.psm8.kcalibi.shopreceipts.BarcodeResult
import io.github.psm8.kcalibi.shopreceipts.BiedronkaError
import io.github.psm8.kcalibi.shopreceipts.DownloadedReceipts
import io.github.psm8.kcalibi.shopreceipts.Money
import io.github.psm8.kcalibi.shopreceipts.Receipt
import io.github.psm8.kcalibi.shopreceipts.ReceiptLine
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

    @Test
    fun count_lineOfTheSecondReceiptUnticked_leavesOnlyThatOneOut() {
        val milk = line("5900000000001")
        val juice = line("5900000000002")
        val bread = line("5900000000003")
        val soap = line("5900000000004")
        val complete = BarcodeResult.Found(hasCalories = true, hasPackSize = true)
        val receipts =
            listOf(
                receipt.copy(lines = listOf(milk, juice)),
                receipt.copy(lines = listOf(bread, soap)),
            )
        val state =
            BiedronkaTestUiState(
                downloaded = DownloadedReceipts(receipts, 0, 0, null),
                notFood = setOf(LinePosition(receipt = 1, line = 1)),
                results =
                    mapOf(
                        milk.barcode!! to complete,
                        juice.barcode!! to complete.copy(hasPackSize = false),
                        bread.barcode!! to complete,
                        soap.barcode!! to BarcodeResult.NotFound,
                    ),
            )

        assertEquals(
            BarcodeCount(
                foodLines = 3,
                withCalories = 3,
                withCaloriesAndPackSize = 2,
                failed = 0,
                open = 0,
            ),
            state.count,
        )
    }

    private fun line(barcode: String) =
        ReceiptLine("Line", Barcode(barcode), 1.0, isWeighed = false, Money(100), Money(0))
}
