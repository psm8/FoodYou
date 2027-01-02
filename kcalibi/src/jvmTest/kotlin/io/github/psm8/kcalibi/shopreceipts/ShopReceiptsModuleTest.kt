package io.github.psm8.kcalibi.shopreceipts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.di.applicationCoroutineScope
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSettingsRepository
import io.github.psm8.kcalibi.assumedeating.EatingFixture
import io.github.psm8.kcalibi.assumedeating.FakeEventStore
import io.github.psm8.kcalibi.fakes.InMemoryPreferences
import io.github.psm8.kcalibi.fakes.ReversingCrypto
import io.github.psm8.kcalibi.photologging.FakeCredentials
import io.github.psm8.kcalibi.photologging.FakePhotoServer
import io.github.psm8.kcalibi.photologging.domain.PhotoServer
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentialsRepository
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdate
import io.github.psm8.kcalibi.photologging.photoLogging
import io.github.psm8.kcalibi.photologging.testCredentials
import io.github.psm8.kcalibi.receiptmatching.LineAnswer
import io.github.psm8.kcalibi.receiptmatching.SentLine
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import org.koin.dsl.koinApplication
import org.koin.dsl.module

class ShopReceiptsModuleTest {
    private val eventStore = FakeEventStore()
    private val notifier = InMemoryEventNotifier()
    private val eating = EatingFixture(eventStore = eventStore, notifier = notifier)
    private val databases =
        FakeFoodDatabases(eventStore) {
            RemoteData.Success(publicProduct(it, "Yoghurt", kcal = 60.0, pack = "400 g"))
        }
    private val photoServer = FakePhotoServer()
    private val koin = koinApplication {
        modules(
            module {
                photoLogging()
                single<PhotoServer> { photoServer }
                single<PhotoServerCredentialsRepository> { FakeCredentials(testCredentials) }
                shopReceipts()
                single { FoodsToSuggest { emptyList() } }
                single<DataStore<Preferences>> { InMemoryPreferences() }
                single<EventStore> { eventStore }
                single<EventNotifier> { notifier }
                single { eating.service }
                single { eating.stashService }
                single { databases.userProductService }
                single { databases.userRecipeService }
                single { databases.openFoodFactsService }
                single<OpenFoodFactsSettingsRepository> { databases.settings }
                single { OwnProductBarcodes { null } }
                single<SoftwareCrypto> { ReversingCrypto }
                single<Clock> { Clock.System }
                single<Logger> { Logger }
                applicationCoroutineScope { CoroutineScope(Dispatchers.Default + Job()) }
            }
        )
    }
        .koin

    @AfterTest fun tearDown() = koin.close()

    @Test
    fun services_thatHoldTheLockAndTheDownload_existOnce() {
        assertSame(koin.get<BiedronkaReceiptService>(), koin.get<BiedronkaReceiptService>())
        assertSame(koin.get<BiedronkaConnectionService>(), koin.get<BiedronkaConnectionService>())
        assertSame(koin.get<ReceiptFoodService>(), koin.get<ReceiptFoodService>())
    }

    @Test
    fun matchesOfTheUser_areSentToThePhotoServer_whenTheyWereMade() = runBlocking {
        val receipt =
            ReceiptDownloadedEvent(
                ReceiptId(Shop.Biedronka, "1"),
                """{"date": "2026-01-10T17:00:00", "total_price": 5.0, "items": [
                    {"name": "Bag", "ean": "1", "quantity": 1,
                    "total_price_without_discount": 1.0},
                    {"name": "SerGouda", "ean": "1234567", "quantity": 2,
                    "total_price_without_discount": 5.0}]}""",
                connectedAt = Instant.parse("2026-01-01T00:00:00Z"),
            )
        eventStore.publishAll(mapOf(RECEIPTS_STREAM to listOf(receipt)))
        val before = Clock.System.now()
        // The handler can subscribe after the first event.
        delay(200.milliseconds)

        koin
            .get<ReceiptFoodService>()
            .match(ReceiptLineId(receipt.receiptId, 1), ProductMatch.NotFood)

        val sent = sentMatch()
        assertEquals(
            SentLine(
                "biedronka",
                "SerGouda",
                productNumber = "1234567",
                amount = 2.0,
                perKilogram = false,
                price = 2.5,
                date = LocalDate(2026, 1, 10),
            ) to LineAnswer.NotFood,
            sent?.let { it.line to it.answer },
        )
        assertTrue(sent!!.matchedAt in before..Clock.System.now())
    }

    @Test
    fun matchOnAChosenReceipt_isSentToThePhotoServer() = runBlocking {
        val receipt = yoghurt(connectedAt = Instant.parse("2026-01-11T00:00:00Z"))
        val ids = listOf(receipt.receiptId)
        val offer = ReceiptsOfferedEvent(ids, isCountedAsToday = false)
        eventStore.publishAll(mapOf(RECEIPTS_STREAM to listOf(receipt, offer)))
        val chosen = OfferedReceiptsChosenEvent(ids, emptyList(), chosenAt = Clock.System.now())
        assertEquals(400.0, gramsAddedAfter(chosen))

        koin
            .get<ReceiptFoodService>()
            .match(ReceiptLineId(receipt.receiptId, 0), ProductMatch.NotFood)

        assertEquals(LineAnswer.NotFood, sentMatch()?.answer)
    }

    @Test
    fun correctionOfAddedFood_isSentToThePhotoServer() = runBlocking {
        val receipt = yoghurt(connectedAt = Instant.parse("2026-01-01T00:00:00Z"))
        assertEquals(400.0, gramsAddedAfter(receipt))
        val own = databases.addOwn("5900000000001", "Own yoghurt", pack = "350 g")

        koin.get<ReceiptFoodService>().correct(ReceiptLineId(receipt.receiptId, 0), own)

        assertEquals("Yoghurt", sentMatch()?.line?.name)
        assertEquals(350.0, eating.stashService.observeBatches().first().single().weightLeft.grams)
    }

    @Test
    fun downloadedReceipt_addsItsFood() = runBlocking {
        val receipt = yoghurt(connectedAt = Instant.parse("2026-01-01T00:00:00Z"))

        assertEquals(400.0, gramsAddedAfter(receipt))
    }

    @Test
    fun chosenReceipt_addsItsFood() = runBlocking {
        val receipt = yoghurt(connectedAt = Instant.parse("2026-01-11T00:00:00Z"))
        val ids = listOf(receipt.receiptId)
        val offer = ReceiptsOfferedEvent(ids, isCountedAsToday = false)
        eventStore.publishAll(mapOf(RECEIPTS_STREAM to listOf(receipt, offer)))

        val chosen = OfferedReceiptsChosenEvent(ids, emptyList(), chosenAt = Clock.System.now())

        assertEquals(400.0, gramsAddedAfter(chosen))
    }

    /** Null when none arrives. */
    private suspend fun sentMatch(): PhotoUpdate.RememberLineMatch? =
        withTimeoutOrNull(10.seconds) {
            while (photoServer.updates.isEmpty()) delay(20.milliseconds)
            photoServer.updates.single() as PhotoUpdate.RememberLineMatch
        }

    private fun yoghurt(connectedAt: Instant) =
        ReceiptDownloadedEvent(
            ReceiptId(Shop.Biedronka, "1"),
            """{"date": "2026-01-10T17:00:00", "total_price": 5.0, "items":
                [{"name": "Yoghurt", "ean": "5900000000001", "quantity": 1,
                "total_price_without_discount": 5.0}]}""",
            connectedAt,
        )

    private suspend fun gramsAddedAfter(event: ReceiptEvent): Double? {
        eventStore.publishAll(mapOf(RECEIPTS_STREAM to listOf(event)))
        val added =
            withTimeoutOrNull(10.seconds) {
                // The handler can subscribe after the first one.
                while (eating.stashService.observeBatches().first().isEmpty()) {
                    notifier.notify(listOf(event))
                    delay(50.milliseconds)
                }
                eating.stashService.observeBatches().first().single()
            }
        return added?.weightLeft?.grams
    }
}
