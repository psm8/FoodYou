package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.runtime.*
import io.github.psm8.kcalibi.features.assumedeating.UnchosenUsePeriod
import io.github.psm8.kcalibi.photologging.domain.NameSuggestion
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnection
import io.github.psm8.kcalibi.shopreceipts.BiedronkaError
import io.github.psm8.kcalibi.shopreceipts.BiedronkaLogin
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import io.github.psm8.kcalibi.shopreceipts.ProductMatch
import io.github.psm8.kcalibi.shopreceipts.Receipt
import io.github.psm8.kcalibi.shopreceipts.ReceiptFood
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.ReceiptLine
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineId
import io.github.psm8.kcalibi.shopreceipts.ShopProblem
import io.github.psm8.kcalibi.shopreceipts.StoredReceipt
import io.github.psm8.kcalibi.shopreceipts.toShopProblem
import io.github.psm8.kcalibi.stash.domain.BatchId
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
)

/**
 * @property readable newest first.
 * @property unreadable how many more are stored, but in a form the app does not know.
 */
@Immutable
internal data class ReceiptsUiState(val readable: List<ReadableReceipt>, val unreadable: Int) {
    fun find(id: ReceiptLineId): LineUiState? =
        readable.find { it.id == id.receiptId }?.lines?.find { it.id == id }
}

/** @property unmatched how many lines wait for the user to say what they are. */
@Immutable
internal data class ReadableReceipt(
    val id: ReceiptId,
    val receipt: Receipt,
    val lines: List<LineUiState>,
    val unmatched: Int,
)

/**
 * @property found the food that was found for it, also when it could not be added.
 * @property suggestion what the photo server thinks it is, as long as the user has to say it.
 * @property unchosenUsePeriod set until the user says how long this big purchase lasts.
 */
@Immutable
internal data class LineUiState(
    val id: ReceiptLineId,
    val line: ReceiptLine,
    val outcome: LineOutcome,
    val found: ProductMatch.Food? = null,
    val suggestion: NameSuggestion? = null,
    val unchosenUsePeriod: UnchosenUsePeriod? = null,
)

internal fun receiptsUiState(
    stored: List<StoredReceipt>,
    food: ReceiptFood,
    notLookedUp: LineOutcome.NotLookedUp,
    unchosenUsePeriods: Map<BatchId, UnchosenUsePeriod>,
): ReceiptsUiState =
    ReceiptsUiState(
        readable =
            stored
                .mapNotNull { it.toReadable(food, notLookedUp, unchosenUsePeriods) }
                .sortedByDescending { it.receipt.date },
        unreadable = stored.count { it.receipt == null },
    )

private fun StoredReceipt.toReadable(
    food: ReceiptFood,
    notLookedUp: LineOutcome.NotLookedUp,
    unchosenUsePeriods: Map<BatchId, UnchosenUsePeriod>,
): ReadableReceipt? {
    val receipt = receipt ?: return null
    val lines =
        receipt.lines.map {
            val outcome = food.outcomeOf(this, it, notLookedUp)
            LineUiState(
                id = ReceiptLineId(id, it.number),
                line = it,
                outcome = outcome,
                found = food.foodOf(this, it),
                suggestion = food.suggestionFor(this, it),
                unchosenUsePeriod =
                    (outcome as? LineOutcome.Added)?.let { unchosenUsePeriods[it.batchId] },
            )
        }
    return ReadableReceipt(id, receipt, lines, unmatched = food.unmatchedIn(this))
}

internal fun shopReceiptsUiState(
    login: LoginUiState,
    connection: BiedronkaConnection?,
    isDownloading: Boolean,
    receipts: ReceiptsUiState,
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
            receipts.readable.isEmpty() &&
                receipts.unreadable == 0 &&
                !isDownloading &&
                connection?.checkedAt != null &&
                connection.problem == null &&
                connection.missing.isEmpty(),
    )
