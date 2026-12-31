package io.github.psm8.kcalibi.features.shopreceipts

import com.maksimowiczm.foodyou.app.runKoin
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.SearchDao
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.userproduct.application.UserProductService
import com.maksimowiczm.foodyou.userproduct.domain.UserProductCommand
import com.maksimowiczm.foodyou.userproduct.domain.toSnapshot
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import io.github.psm8.kcalibi.shopreceipts.ProductMatch
import io.github.psm8.kcalibi.shopreceipts.ReceiptDownloadedEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptFoodService
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineId
import io.github.psm8.kcalibi.shopreceipts.Shop
import io.github.psm8.kcalibi.stash.application.StashService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class ReceiptFoodIntegrationTest {
    /** Asks nobody, because requests to Open Food Facts are off until the user allows them. */
    @Test
    fun downloaded_receipt_adds_the_own_product_with_its_barcode() = runTest {
        runKoin {
            val barcode = checkNotNull(ownYoghurt.barcode).value
            get<UserProductService>().handle(ownYoghurt.id, UserProductCommand.Create(ownYoghurt))
            val _ = get<SearchDao>().observeCountByBarcode(barcode, emptySet()).first { it > 0 }
            val receipt =
                ReceiptDownloadedEvent(
                    ReceiptId(Shop.Biedronka, "1"),
                    """{"date": "2026-01-10T17:00:00", "total_price": 5.0, "items":
                        [{"name": "Yoghurt", "ean": "$barcode", "quantity": 2,
                        "total_price_without_discount": 5.0}]}""",
                    connectedAt = Instant.parse("2026-01-01T00:00:00Z"),
                )

            get<EventStore>().publishAll(mapOf("ShopReceipts" to listOf(receipt)))
            get<EventNotifier>().notify(receipt)

            // In real time, like the databases.
            val batch =
                withContext(Dispatchers.Default) {
                    withTimeoutOrNull(10.seconds) {
                        get<StashService>().observeBatches().first { it.isNotEmpty() }.single()
                    }
                }
            assertEquals(800.0, batch?.amountLeft?.absoluteQuantity?.forceWeight()?.grams)
            val food = get<ReceiptFoodService>().observeStored().first { it.lines.isNotEmpty() }
            assertIs<LineOutcome.Added>(food.lines.values.single().outcome)
        }
    }

    /** The whole flow: a known product counts at once, one is matched and one is not mine. */
    @Test
    fun matched_line_is_added_and_one_that_is_not_mine_is_taken_out() = runTest {
        runKoin {
            val barcode = checkNotNull(ownYoghurt.barcode).value
            get<UserProductService>().handle(ownYoghurt.id, UserProductCommand.Create(ownYoghurt))
            val _ = get<SearchDao>().observeCountByBarcode(barcode, emptySet()).first { it > 0 }
            val id = ReceiptId(Shop.Biedronka, "1")
            val receipt =
                ReceiptDownloadedEvent(
                    id,
                    """{"date": "2026-01-10T17:00:00", "total_price": 10.0, "items": [
                        {"name": "Yoghurt", "ean": "$barcode", "quantity": 2,
                        "total_price_without_discount": 5.0},
                        {"name": "Rolls", "ean": "1234567", "quantity": 3,
                        "total_price_without_discount": 5.0}]}""",
                    connectedAt = Instant.parse("2026-01-01T00:00:00Z"),
                )
            val service = get<ReceiptFoodService>()
            suspend fun stashBecomes(vararg grams: Double) =
                assertNotNull(
                    withContext(Dispatchers.Default) {
                        withTimeoutOrNull(10.seconds) {
                            get<StashService>().observeBatches().first { batches ->
                                batches.map {
                                    it.amountLeft.absoluteQuantity.forceWeight().grams
                                } == grams.toList()
                            }
                        }
                    },
                    "The stash never held ${grams.toList()} g",
                )

            get<EventStore>().publishAll(mapOf("ShopReceipts" to listOf(receipt)))
            get<EventNotifier>().notify(receipt)
            val _ = stashBecomes(800.0)
            assertEquals(1, service.unmatchedLines.first())

            val rolls =
                ProductMatch.Food(
                    ownYoghurt.toSnapshot(),
                    servingQuantity = null,
                    packageQuantity = null,
                    pieceQuantity = 60.grams.toAbsoluteQuantity(),
                )
            service.match(ReceiptLineId(id, 1), rolls)
            val _ = stashBecomes(800.0, 180.0)
            assertEquals(0, service.unmatchedLines.first())

            service.markNotMine(ReceiptLineId(id, 0))
            val _ = stashBecomes(180.0)
        }
    }
}
