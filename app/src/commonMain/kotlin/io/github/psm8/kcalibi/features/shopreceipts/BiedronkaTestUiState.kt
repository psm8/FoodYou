package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.runtime.*
import io.github.psm8.kcalibi.shopreceipts.Barcode
import io.github.psm8.kcalibi.shopreceipts.BarcodeCount
import io.github.psm8.kcalibi.shopreceipts.BarcodeResult
import io.github.psm8.kcalibi.shopreceipts.BiedronkaError
import io.github.psm8.kcalibi.shopreceipts.BiedronkaLogin
import io.github.psm8.kcalibi.shopreceipts.Receipt
import io.github.psm8.kcalibi.shopreceipts.ReceiptLine
import io.github.psm8.kcalibi.shopreceipts.countBarcodes
import kotlin.time.Instant

/** The place of a line in [BiedronkaTestUiState.receipts]. */
internal data class LinePosition(val receipt: Int, val line: Int)

/**
 * @property login set while the shop's login page is open.
 * @property isBusy while the shop is asked.
 * @property isDownloaded also true when the shop had no receipts.
 * @property unreadable how many downloaded receipts the app could not read.
 * @property lookupsLeft null when no barcodes are being looked up.
 */
@Immutable
internal data class BiedronkaTestUiState(
    val login: BiedronkaLogin? = null,
    val isBusy: Boolean = false,
    val error: BiedronkaError? = null,
    val isDownloaded: Boolean = false,
    val receipts: List<Receipt> = emptyList(),
    val unreadable: Int = 0,
    val notFood: Set<LinePosition> = emptySet(),
    val results: Map<Barcode, BarcodeResult> = emptyMap(),
    val lookupsLeft: Int? = null,
) {
    val foodLines: List<ReceiptLine>
        get() = receipts.flatMapIndexed { receipt, it ->
            it.lines.filterIndexed { line, _ -> LinePosition(receipt, line) !in notFood }
        }

    val count: BarcodeCount
        get() = countBarcodes(foodLines, results)
}

@Immutable internal data class ConnectionTimes(val connectedAt: Instant, val refreshedAt: Instant?)
