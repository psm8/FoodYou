package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.runtime.*
import io.github.psm8.kcalibi.shopreceipts.Barcode
import io.github.psm8.kcalibi.shopreceipts.BarcodeCount
import io.github.psm8.kcalibi.shopreceipts.BarcodeResult
import io.github.psm8.kcalibi.shopreceipts.BiedronkaError
import io.github.psm8.kcalibi.shopreceipts.BiedronkaLogin
import io.github.psm8.kcalibi.shopreceipts.DownloadedReceipts
import io.github.psm8.kcalibi.shopreceipts.Receipt
import io.github.psm8.kcalibi.shopreceipts.ReceiptLine
import io.github.psm8.kcalibi.shopreceipts.countBarcodes

/** The place of a line in [BiedronkaTestUiState.receipts]. */
internal data class LinePosition(val receipt: Int, val line: Int)

/**
 * @property login set while the shop's login page is open.
 * @property isBusy while the shop is asked.
 * @property isDownloaded also true when the shop had no receipts.
 * @property isIncomplete whether an error ended the download of [receipts] early.
 * @property unreadable how many downloaded receipts the app could not read.
 * @property notSent how many receipts the shop did not send.
 * @property lookupsLeft null when no barcodes are being looked up.
 */
@Immutable
internal data class BiedronkaTestUiState(
    val login: BiedronkaLogin? = null,
    val isBusy: Boolean = false,
    val error: BiedronkaError? = null,
    val isDownloaded: Boolean = false,
    val receipts: List<Receipt> = emptyList(),
    val isIncomplete: Boolean = false,
    val unreadable: Int = 0,
    val notSent: Int = 0,
    val notFood: Set<LinePosition> = emptySet(),
    val results: Map<Barcode, BarcodeResult> = emptyMap(),
    val lookupsLeft: Int? = null,
) {
    /** Whether the user can start something new. */
    val isIdle: Boolean
        get() = !isBusy && lookupsLeft == null

    val foodLines: List<ReceiptLine>
        get() = receipts.flatMapIndexed { receipt, it ->
            it.lines.filterIndexed { line, _ -> LinePosition(receipt, line) !in notFood }
        }

    val count: BarcodeCount
        get() = countBarcodes(foodLines, results)

    /** Keeps the receipts shown so far when a failed download brought none. */
    fun withDownloaded(downloaded: DownloadedReceipts): BiedronkaTestUiState {
        val hasNone = downloaded.receipts.isEmpty() && downloaded.unreadable == 0
        if (hasNone && downloaded.error != null) return this
        return copy(
            isDownloaded = true,
            receipts = downloaded.receipts,
            isIncomplete = downloaded.error != null,
            unreadable = downloaded.unreadable,
            notSent = downloaded.notSent,
            notFood = emptySet(),
        )
    }
}
