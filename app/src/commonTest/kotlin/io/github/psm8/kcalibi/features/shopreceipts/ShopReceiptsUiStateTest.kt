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
    private val connection =
        BiedronkaConnection(
            BiedronkaConnection.EncryptedTokens(
                access = SoftwareEncrypted(byteArrayOf(1)),
                refresh = SoftwareEncrypted(byteArrayOf(2)),
            )
        )

    @Test
    fun receipts_areNewestFirst_andUnreadableOnesOnlyCounted() {
        val stored =
            listOf(
                receipt("old", date = LocalDateTime(2026, 1, 2, 9, 0)),
                StoredReceipt(ReceiptId(Shop.Biedronka, "unreadable"), null),
                receipt("new", date = LocalDateTime(2026, 1, 10, 9, 0)),
            )

        val state = state(stored = stored)

        assertEquals(listOf("new", "old"), state.receipts.map { it.id.number })
        assertEquals(1, state.unreadable)
    }

    @Test
    fun check_isShownWhileItRunsWithWhatIsKnownFromTheLastOne() {
        val checkedAt = Instant.parse("2026-01-10T18:00:00Z")
        val checked = connection.copy(checkedAt = checkedAt, missing = setOf("1", "2"))

        val state = state(checked, isDownloading = true)

        assertTrue(state.isBusy)
        assertEquals(checkedAt, state.checkedAt)
        assertEquals(2, state.missing)
        assertFalse(state(checked).isBusy)
    }

    @Test
    fun noReceipts_isOnlySaidWhenACheckWorkedAndFoundNone() {
        val checked = connection.copy(checkedAt = Instant.parse("2026-01-10T18:00:00Z"))
        val unreadable = StoredReceipt(ReceiptId(Shop.Biedronka, "1"), null)

        assertTrue(state(checked).hasNoReceipts)
        assertFalse(state(connection).hasNoReceipts)
        assertFalse(state(checked, isDownloading = true).hasNoReceipts)
        assertFalse(state(checked.copy(problem = ShopProblem.ShopNotWorking)).hasNoReceipts)
        assertFalse(state(checked.copy(missing = setOf("1"))).hasNoReceipts)
        assertFalse(state(checked, stored = listOf(unreadable)).hasNoReceipts)
    }

    @Test
    fun expiredLogin_asksToLogInAgain_alsoAfterAFailedAttempt() {
        val expired = connection.copy(problem = ShopProblem.LoginExpired)
        assertEquals(ShopProblem.LoginExpired, state(expired).problem)
        assertTrue(state(expired).needsLogin)

        val failedAgain = state(expired, LoginUiState(error = BiedronkaError.ConnectionLost))
        assertEquals(ShopProblem.NoConnection, failedAgain.problem)
        assertTrue(failedAgain.needsLogin)
    }

    @Test
    fun otherProblem_canBeCheckedAgainWithoutALogin() {
        assertFalse(state(connection.copy(problem = ShopProblem.NoConnection)).needsLogin)
        assertFalse(state(connection.copy(problem = ShopProblem.ShopNotWorking)).needsLogin)
    }

    @Test
    fun failedLogin_saysWhetherTheLoginOrTheShopIsToBlame() {
        fun problemAfter(error: BiedronkaError) =
            state(connection = null, LoginUiState(error = error)).problem

        assertEquals(ShopProblem.LoginExpired, problemAfter(BiedronkaError.LoginRejected))
        assertEquals(ShopProblem.NoConnection, problemAfter(BiedronkaError.NoConnection))
        assertEquals(
            ShopProblem.ShopNotWorking,
            problemAfter(BiedronkaError.BlockedByBotProtection),
        )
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

    private fun receipt(number: String, date: LocalDateTime) =
        StoredReceipt(
            ReceiptId(Shop.Biedronka, number),
            Receipt(date, emptyList(), Money(0), Money(0)),
        )
}
