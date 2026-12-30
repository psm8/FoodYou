package io.github.psm8.kcalibi.features.shopreceipts

import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnection
import io.github.psm8.kcalibi.shopreceipts.BiedronkaError
import io.github.psm8.kcalibi.shopreceipts.Money
import io.github.psm8.kcalibi.shopreceipts.Receipt
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.Shop
import io.github.psm8.kcalibi.shopreceipts.ShopProblem
import io.github.psm8.kcalibi.shopreceipts.StoredReceipt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime

class ShopReceiptsUiStateTest {
    private val checkedAt = Instant.parse("2026-01-10T18:00:00Z")
    private val connection =
        BiedronkaConnection(
            accessToken = SoftwareEncrypted(byteArrayOf(1)),
            refreshToken = SoftwareEncrypted(byteArrayOf(2)),
            checkedAt = checkedAt,
        )

    @Test
    fun receipts_areNewestFirst_withoutADateLast_andUnreadableOnesOnlyCounted() {
        val stored =
            listOf(
                receipt("undated", date = null),
                receipt("old", date = LocalDateTime(2026, 1, 2, 9, 0)),
                StoredReceipt(ReceiptId(Shop.Biedronka, "unreadable"), null),
                receipt("new", date = LocalDateTime(2026, 1, 10, 9, 0)),
            )

        val state = state(stored = stored)

        assertEquals(listOf("new", "old", "undated"), state.receipts.map { it.id.number })
        assertEquals(1, state.unreadable)
    }

    @Test
    fun expiredLogin_asksToLogInAgain_alsoAfterAFailedAttempt() {
        val expired = connection.copy(problem = ShopProblem.LoginExpired)
        assertEquals(ShopMessage.LoginExpired, state(expired).message)
        assertTrue(state(expired).needsLogin)

        val failedAgain = state(expired, LoginUiState(error = BiedronkaError.LoginRejected))
        assertEquals(ShopMessage.LoginFailed, failedAgain.message)
        assertTrue(failedAgain.needsLogin)
    }

    @Test
    fun otherProblem_canBeCheckedAgainWithoutALogin() {
        assertFalse(state(connection.copy(problem = ShopProblem.NoConnection)).needsLogin)
        assertFalse(state(connection.copy(problem = ShopProblem.ShopNotWorking)).needsLogin)
    }

    @Test
    fun failedLogin_saysWhetherTheLoginOrTheShopIsToBlame() {
        fun messageAfter(error: BiedronkaError) =
            state(connection = null, LoginUiState(error = error)).message

        assertEquals(ShopMessage.LoginFailed, messageAfter(BiedronkaError.LoginRejected))
        assertEquals(ShopMessage.NoConnection, messageAfter(BiedronkaError.NoConnection))
        assertEquals(
            ShopMessage.ShopNotWorking,
            messageAfter(BiedronkaError.BlockedByBotProtection),
        )
    }

    @Test
    fun lastChecked_isOnlyShownWhenItWorked() {
        assertEquals(checkedAt, state().checkedAt)
        assertEquals(
            null,
            state(connection.copy(problem = ShopProblem.ShopNotWorking)).checkedAt,
        )
        assertEquals(null, state(isDownloading = true).checkedAt)
    }

    @Test
    fun moneyText_hasTwoDecimalsAndTheSignOfReturnedDeposits() {
        assertEquals("5.09 zł", Money(509).text())
        assertEquals("-0.50 zł", Money(-50).text())
    }

    private fun state(
        connection: BiedronkaConnection? = this.connection,
        login: LoginUiState = LoginUiState(),
        isDownloading: Boolean = false,
        stored: List<StoredReceipt> = emptyList(),
    ) = shopReceiptsUiState(login, connection, isDownloading, stored)

    private fun receipt(number: String, date: LocalDateTime?) =
        StoredReceipt(
            ReceiptId(Shop.Biedronka, number),
            Receipt(date, emptyList(), Money(0), Money(0)),
        )
}
