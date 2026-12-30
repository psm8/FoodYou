package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.runtime.*
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnection
import io.github.psm8.kcalibi.shopreceipts.BiedronkaError
import io.github.psm8.kcalibi.shopreceipts.BiedronkaLogin
import io.github.psm8.kcalibi.shopreceipts.Receipt
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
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

/** What the screen says about the shop. */
internal enum class ShopMessage {
    LoginFailed,
    LoginExpired,
    NoConnection,
    ShopNotWorking,
}

/**
 * @property checkedAt when the shop was last asked. Null when that is not known to have worked.
 * @property receipts newest first.
 * @property unreadable how many more receipts are stored, but in a form the app does not know.
 */
@Immutable
internal data class ShopReceiptsUiState(
    val login: LoginUiState,
    val isConnected: Boolean,
    val needsLogin: Boolean,
    val isBusy: Boolean,
    val message: ShopMessage?,
    val checkedAt: Instant?,
    val receipts: List<ReadReceipt>,
    val unreadable: Int,
)

@Immutable internal data class ReadReceipt(val id: ReceiptId, val receipt: Receipt)

internal fun shopReceiptsUiState(
    login: LoginUiState,
    connection: BiedronkaConnection?,
    isDownloading: Boolean,
    stored: List<StoredReceipt>,
): ShopReceiptsUiState {
    val isBusy = login.isRunning || isDownloading
    val problem = connection?.problem
    return ShopReceiptsUiState(
        login = login,
        isConnected = connection != null,
        needsLogin = connection == null || problem == ShopProblem.LoginExpired,
        isBusy = isBusy,
        message = login.error?.toLoginMessage() ?: problem?.toMessage(),
        checkedAt = connection?.checkedAt.takeIf { !isBusy && problem == null },
        receipts =
            stored
                .mapNotNull { (id, receipt) -> receipt?.let { ReadReceipt(id, it) } }
                .sortedByDescending { it.receipt.date },
        unreadable = stored.count { it.receipt == null },
    )
}

private fun BiedronkaError.toLoginMessage(): ShopMessage =
    when (val problem = toShopProblem()) {
        ShopProblem.LoginExpired -> ShopMessage.LoginFailed
        else -> problem.toMessage()
    }

internal fun ShopProblem.toMessage(): ShopMessage =
    when (this) {
        ShopProblem.LoginExpired -> ShopMessage.LoginExpired
        ShopProblem.NoConnection -> ShopMessage.NoConnection
        ShopProblem.ShopNotWorking -> ShopMessage.ShopNotWorking
    }
