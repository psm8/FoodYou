package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.runtime.*
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnection
import io.github.psm8.kcalibi.shopreceipts.BiedronkaError
import io.github.psm8.kcalibi.shopreceipts.BiedronkaLogin
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import io.github.psm8.kcalibi.shopreceipts.Receipt
import io.github.psm8.kcalibi.shopreceipts.ReceiptFood
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.ReceiptLine
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineId
import io.github.psm8.kcalibi.shopreceipts.ReceiptOffer
import io.github.psm8.kcalibi.shopreceipts.ShopProblem
import io.github.psm8.kcalibi.shopreceipts.StoredReceipt
import io.github.psm8.kcalibi.shopreceipts.toShopProblem
import kotlin.time.Instant

/**
 * @property page set while the shop's login page is open.
 * @property isRunning while the shop is asked to accept the login.
 * @property error why the last login did not work.
 */
@Immutable
internal data class LoginUiState(
    val page: BiedronkaLogin? = null,
    val isRunning: Boolean = false,
    val error: BiedronkaError? = null,
)

/**
 * @property problem of the last login when it did not work, otherwise of the last download.
 * @property checkedAt when the shop was last asked.
 * @property missing how many more receipts the shop listed but did not send yet.
 * @property hasNoReceipts whether the last check found none. Also true for up to 5 minutes when the
 *   app was killed during the very first check.
 */
@Immutable
internal data class ShopReceiptsUiState(
    val login: LoginUiState,
    val isConnected: Boolean,
    val needsLogin: Boolean,
    val isBusy: Boolean,
    val problem: ShopProblem?,
    val checkedAt: Instant?,
    val receipts: ReceiptsUiState,
    val missing: Int,
    val hasNoReceipts: Boolean,
    val asksBeforeAdding: Boolean,
)

/**
 * @property offered those the user is asked about, newest first.
 * @property readable the others, those with lines to confirm first, then newest first.
 * @property unreadable how many more are stored, but in a form the app does not know.
 */
@Immutable
internal data class ReceiptsUiState(
    val offered: List<OfferedReceipt>,
    val readable: List<ReadableReceipt>,
    val unreadable: Int,
) {
    val ticked: Int
        get() = offered.count { it.isTicked }
}

@Immutable
internal data class OfferedReceipt(
    val id: ReceiptId,
    val receipt: Receipt,
    val isCountedAsToday: Boolean,
    val isTicked: Boolean,
)

/** @property isCountedAsToday whether lines the user confirms count as bought then. */
@Immutable
internal data class ReadableReceipt(
    val id: ReceiptId,
    val receipt: Receipt,
    val lines: List<LineUiState>,
    val isCountedAsToday: Boolean = false,
) {
    /** What the user says by confirming: whether each line that waits for it is theirs. */
    val ticks: Map<Int, Boolean>
        get() = lines.mapNotNull { line -> line.isTicked?.let { line.id.number to it } }.toMap()
}

/** @property isTicked null when the line does not wait for the user to confirm it. */
@Immutable
internal data class LineUiState(
    val id: ReceiptLineId,
    val line: ReceiptLine,
    val outcome: LineOutcome,
    val isTicked: Boolean? = null,
)

/**
 * What the user ticked or unticked and has not confirmed yet.
 *
 * @property unticked the offered receipts, which start ticked.
 */
internal data class Ticks(
    val unticked: Set<ReceiptId> = emptySet(),
    val lines: Map<ReceiptLineId, Boolean> = emptyMap(),
)

internal fun receiptsUiState(
    stored: List<StoredReceipt>,
    food: ReceiptFood,
    notLookedUp: LineOutcome.NotLookedUp,
    ticks: Ticks,
): ReceiptsUiState =
    ReceiptsUiState(
        offered =
            stored
                .mapNotNull { it.toOffered(ticks.unticked) }
                .sortedByDescending { it.receipt.date },
        readable =
            stored
                .filter { it.openOffer == null }
                .mapNotNull { it.toReadable(food, notLookedUp, ticks.lines) }
                .sortedWith(
                    compareByDescending<ReadableReceipt> { it.ticks.isNotEmpty() }
                        .thenByDescending { it.receipt.date }
                ),
        unreadable = stored.count { it.receipt == null },
    )

private fun StoredReceipt.toOffered(unticked: Set<ReceiptId>): OfferedReceipt? {
    val receipt = receipt ?: return null
    val offer = openOffer ?: return null
    return OfferedReceipt(id, receipt, offer.isCountedAsToday, isTicked = id !in unticked)
}

private fun StoredReceipt.toReadable(
    food: ReceiptFood,
    notLookedUp: LineOutcome.NotLookedUp,
    ticks: Map<ReceiptLineId, Boolean>,
): ReadableReceipt? {
    val receipt = receipt ?: return null
    val lines =
        receipt.lines.map {
            val lineId = ReceiptLineId(id, it.number)
            val outcome = food.outcomeOf(this, it, notLookedUp)
            val isTicked =
                if (outcome is LineOutcome.Unconfirmed)
                    ticks[lineId] ?: (it.barcode !in food.notMine)
                else null
            LineUiState(lineId, it, outcome, isTicked)
        }
    val isCountedAsToday = (offer as? ReceiptOffer.Open)?.isCountedAsToday == true
    return ReadableReceipt(id, receipt, lines, isCountedAsToday)
}

internal fun shopReceiptsUiState(
    login: LoginUiState,
    connection: BiedronkaConnection?,
    isDownloading: Boolean,
    receipts: ReceiptsUiState,
    asksBeforeAdding: Boolean,
): ShopReceiptsUiState =
    ShopReceiptsUiState(
        login = login,
        isConnected = connection != null,
        needsLogin = connection == null || connection.problem == ShopProblem.LoginExpired,
        isBusy = login.isRunning || isDownloading,
        problem = login.error?.toShopProblem() ?: connection?.problem,
        checkedAt = connection?.checkedAt,
        receipts = receipts,
        missing = connection?.missing.orEmpty().size,
        hasNoReceipts =
            receipts.offered.isEmpty() &&
                receipts.readable.isEmpty() &&
                receipts.unreadable == 0 &&
                !isDownloading &&
                connection?.checkedAt != null &&
                connection.problem == null &&
                connection.missing.isEmpty(),
        asksBeforeAdding = asksBeforeAdding,
    )
