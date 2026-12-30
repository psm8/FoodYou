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
 * @property downloaded null before the first download.
 * @property lookupsLeft null when no barcodes are being looked up.
 */
@Immutable
internal data class BiedronkaTestUiState(
    val login: BiedronkaLogin? = null,
    val isBusy: Boolean = false,
    val error: BiedronkaError? = null,
    val downloaded: DownloadedReceipts? = null,
    val notFood: Set<LinePosition> = emptySet(),
    val results: Map<Barcode, BarcodeResult> = emptyMap(),
    val lookupsLeft: Int? = null,
) {
    /** Whether the user can start something new. */
    val isIdle: Boolean
        get() = !isBusy && lookupsLeft == null

    val receipts: List<Receipt>
        get() = downloaded?.receipts.orEmpty()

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
        return copy(downloaded = downloaded, notFood = emptySet())
    }
}
