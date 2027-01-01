package io.github.psm8.kcalibi.features.shopreceipts

import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.userproduct.domain.toSnapshot
import io.github.psm8.kcalibi.features.assumedeating.UnchosenUsePeriod
import io.github.psm8.kcalibi.photologging.domain.NameSuggestion
import io.github.psm8.kcalibi.shopreceipts.Barcode
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnection
import io.github.psm8.kcalibi.shopreceipts.BiedronkaError
import io.github.psm8.kcalibi.shopreceipts.KnownLine
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import io.github.psm8.kcalibi.shopreceipts.Money
import io.github.psm8.kcalibi.shopreceipts.ProductMatch
import io.github.psm8.kcalibi.shopreceipts.Receipt
import io.github.psm8.kcalibi.shopreceipts.ReceiptFood
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.ReceiptLine
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineId
import io.github.psm8.kcalibi.shopreceipts.Shop
import io.github.psm8.kcalibi.shopreceipts.ShopProblem
import io.github.psm8.kcalibi.shopreceipts.ShopProduct
import io.github.psm8.kcalibi.shopreceipts.StoredReceipt
import io.github.psm8.kcalibi.stash.domain.Batch
import io.github.psm8.kcalibi.stash.domain.BatchId
import io.github.psm8.kcalibi.stash.domain.StashId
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
                StoredReceipt(ReceiptId(Shop.Biedronka, "unreadable"), null, isNew = false),
                receipt("new", date = LocalDateTime(2026, 1, 10, 9, 0)),
            )

        val state = state(stored = stored)

        assertEquals(listOf("new", "old"), state.receipts.readable.map { it.id.number })
        assertEquals(1, state.receipts.unreadable)
    }

    @Test
    fun lines_sayWhatBecameOfThem() {
        val added = LineOutcome.Added(BatchId(), food)
        val id = ReceiptId(Shop.Biedronka, "1")
        val known =
            KnownLine(ShopProduct.Public(Barcode(CODE)), added, decidedAt = Instant.DISTANT_PAST)
        val lines = listOf(line(4, CODE), line(5, CODE), line(6, barcode = null))
        val receipt = Receipt(LocalDateTime(2026, 1, 2, 9, 0), lines, Money(0), Money(0))
        val batch = Batch(added.batchId, StashId(), food, addedAt = Instant.DISTANT_PAST)
        val unchosen = UnchosenUsePeriod(batch, usePlan = null)

        val state =
            receiptsUiState(
                listOf(StoredReceipt(id, receipt, isNew = true)),
                ReceiptFood(mapOf(ReceiptLineId(id, 4) to known)),
                LineOutcome.NotLookedUp.OpenFoodFactsOff,
                unchosenUsePeriods = mapOf(added.batchId to unchosen),
            )

        assertEquals(
            listOf(
                LineUiState(
                    ReceiptLineId(id, 4),
                    lines[0],
                    added,
                    found = ProductMatch.Food(food.snapshot, null, null),
                    unchosenUsePeriod = unchosen,
                ),
                LineUiState(
                    ReceiptLineId(id, 5),
                    lines[1],
                    LineOutcome.NotLookedUp.OpenFoodFactsOff,
                ),
                LineUiState(ReceiptLineId(id, 6), lines[2], LineOutcome.NoPublicBarcode),
            ),
            state.readable.single().lines,
        )
        assertEquals(1, state.readable.single().unmatched)
    }

    @Test
    fun suggestion_isOnlyShownWhileTheUserHasToSayWhatTheLineIs() {
        val id = ReceiptId(Shop.Biedronka, "1")
        val outcomes =
            listOf(
                LineOutcome.NoFood,
                LineOutcome.NoCalories(ProductMatch.Food(food.snapshot, null, null)),
                LineOutcome.NoPackSize(ProductMatch.Food(food.snapshot, null, null)),
                LineOutcome.Added(BatchId(), food),
                LineOutcome.NotFood,
            )
        val product = ShopProduct.Public(Barcode(CODE))
        val suggestion = NameSuggestion.NameOnly("Yoghurt", isUnsure = true)
        val known =
            outcomes.withIndex().associate { (number, outcome) ->
                ReceiptLineId(id, number) to KnownLine(product, outcome, Instant.DISTANT_PAST)
            }
        val lines = outcomes.indices.map { line(it, CODE) }
        val receipt = Receipt(LocalDateTime(2026, 1, 2, 9, 0), lines, Money(0), Money(0))

        val state =
            receiptsUiState(
                listOf(StoredReceipt(id, receipt, isNew = true)),
                ReceiptFood(known, suggestions = mapOf(product to suggestion)),
                LineOutcome.NotLookedUp.OpenFoodFactsOff,
                unchosenUsePeriods = emptyMap(),
            )

        assertEquals(
            listOf(suggestion, suggestion, null, null, null),
            state.readable.single().lines.map { it.suggestion },
        )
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
        val unreadable = StoredReceipt(ReceiptId(Shop.Biedronka, "1"), null, isNew = false)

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
    ) =
        shopReceiptsUiState(
            login,
            connection,
            isDownloading,
            receiptsUiState(
                stored,
                ReceiptFood(),
                LineOutcome.NotLookedUp.BeingLookedUp,
                emptyMap(),
            ),
        )

    private fun receipt(number: String, date: LocalDateTime) =
        StoredReceipt(
            ReceiptId(Shop.Biedronka, number),
            Receipt(date, emptyList(), Money(0), Money(0)),
            isNew = false,
        )

    private val food =
        MeasuredFoodSnapshot(
            ownYoghurt.toSnapshot(),
            FoodSnapshotQuantity.Weight(400.grams, null, null),
        )

    private fun line(number: Int, barcode: String?) =
        ReceiptLine(
            number = number,
            name = "Line",
            barcode = barcode?.let(::Barcode),
            amount = 1.0,
            isWeighed = false,
            price = Money(100),
            discount = Money(0),
        )

    private companion object {
        const val CODE = "5900000000001"
    }
}
