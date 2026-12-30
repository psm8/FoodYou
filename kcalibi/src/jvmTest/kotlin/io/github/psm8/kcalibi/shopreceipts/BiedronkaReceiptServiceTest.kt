package io.github.psm8.kcalibi.shopreceipts

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import io.github.psm8.kcalibi.assumedeating.FakeEventStore
import io.github.psm8.kcalibi.fakes.InMemoryPreferences
import io.github.psm8.kcalibi.fakes.ReversingCrypto
import io.github.psm8.kcalibi.fakes.failingHttpClient
import io.ktor.client.HttpClient
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

/** All receipts here are made up. */
class BiedronkaReceiptServiceTest {
    private val opened = Instant.parse("2026-01-10T18:00:00Z")
    private var now = opened

    private val eventStore = FakeEventStore()
    private val repository = BiedronkaConnectionRepository(InMemoryPreferences())
    private val client = biedronkaHttpClient()
    // Like the scope of the app.
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val receipts = linkedMapOf("1" to MILK)
    private var answer: (Request) -> Answer = ::receiptsOfTheShop
    private val shop = FakeBiedronka { answer(it) }

    @AfterTest
    fun tearDown() {
        scope.cancel()
        client.close()
        shop.close()
    }

    @Test
    fun openedAgain_asksTheShopAtMostEvery5Minutes() = runTest {
        connected()
        val service = service()
        service.openApp()
        val requestsOnce = shop.requests.size

        now = opened + 5.minutes - 1.seconds
        service.openApp()
        assertEquals(requestsOnce, shop.requests.size)

        receipts["2"] = BREAD
        now = opened + 5.minutes
        service.openApp()
        assertEquals(listOf("Milk", "Bread"), service.products())
    }

    @Test
    fun openedAgain_afterTheAppWasClosed_stillWaits5Minutes() = runTest {
        connected()
        service().openApp()
        val requestsOnce = shop.requests.size

        now = opened + 1.minutes
        service().openApp()

        assertEquals(requestsOnce, shop.requests.size)
    }

    @Test
    fun openedAgain_afterTheClockWasSetBack_asksTheShop() = runTest {
        connected()
        val service = service()
        service.openApp()

        receipts["2"] = BREAD
        now = opened - 1.minutes
        service.openApp()

        assertEquals(listOf("Milk", "Bread"), service.products())
    }

    @Test
    fun openedAgain_afterTheShopFailed_waits5MinutesAndThenForgetsTheProblem() = runTest {
        connected()
        val service = service()
        answer = { Answer(503) }
        service.openApp()
        assertEquals(ShopProblem.ShopNotWorking, service.problem())

        answer = ::receiptsOfTheShop
        service.openApp()
        assertEquals(1, shop.requests.size)

        now = opened + 5.minutes
        service.openApp()
        assertEquals(null, service.problem())
        assertEquals(listOf("Milk"), service.products())
    }

    @Test
    fun openedAgain_afterThereWasNoConnection_asksTheShopAtOnce() = runTest {
        connected()
        val offline = service(failingHttpClient(IOException("offline")))
        offline.openApp()
        assertEquals(ShopProblem.NoConnection, offline.problem())

        val service = service()
        service.openApp()

        assertEquals(null, service.problem())
        assertEquals(listOf("Milk"), service.products())
    }

    @Test
    fun askedByTheUser_doesNotWait5Minutes() = runTest {
        connected()
        val service = service()
        service.openApp()

        receipts["2"] = BREAD
        service.download()
        service.finishDownload()

        assertEquals(listOf("Milk", "Bread"), service.products())
    }

    @Test
    fun openedAndAskedAtOnce_downloadsOnce() = runTest {
        connected()
        val asked = CountDownLatch(1)
        val answered = CountDownLatch(1)
        answer = {
            asked.countDown()
            answered.await(10, TimeUnit.SECONDS)
            receiptsOfTheShop(it)
        }
        val service = service()

        service.downloadIfDue()
        asked.await(10, TimeUnit.SECONDS)
        service.download()
        answered.countDown()
        service.finishDownload()

        assertEquals(1, shop.requests.count { it.path == "/v8/transactions/1/" })
        assertEquals(1, eventStore.writes.flatten().size)
    }

    @Test
    fun store_sameReceiptTwice_keepsTheFirst() = runTest {
        val milk = ReceiptId(Shop.Biedronka, "1")
        val stored = receiptDecider.decide(StoreReceipt(milk, MILK), emptySet())

        assertEquals(listOf<ReceiptEvent>(ReceiptDownloadedEvent(milk, MILK)), stored)
        val state = stored.fold(receiptDecider.initialState, receiptDecider.evolve)
        assertEquals(emptyList(), receiptDecider.decide(StoreReceipt(milk, BREAD), state))
    }

    @Test
    fun receiptInAnUnknownForm_isKeptUnchangedAndNotDownloadedAgain() = runTest {
        connected()
        val unknown = """{"form":  "new", "śmietana": 1.50}"""
        receipts["1"] = unknown
        val service = service()

        service.openApp()
        now = opened + 5.minutes
        service.openApp()

        val id = ReceiptId(Shop.Biedronka, "1")
        assertEquals(
            listOf(ReceiptDownloadedEvent(id, unknown)),
            eventStore.writes.flatten(),
        )
        assertEquals(1, shop.requests.count { it.path == "/v8/transactions/1/" })
        assertEquals(listOf(StoredReceipt(id, null)), service.observeReceipts().first())
        assertEquals(null, service.problem())
    }

    @Test
    fun loginExpired_isSaidUntilTheUserLogsInAgain_andMissedReceiptsArrive() = runTest {
        connected()
        val service = service()
        answer = { if (it.path == TOKEN_PATH) Answer(400) else Answer(401) }
        service.openApp()
        assertEquals(ShopProblem.LoginExpired, service.problem())

        answer = {
            if (it.path == TOKEN_PATH) Answer(200, TOKENS) else receiptsOfTheShop(it)
        }
        assertEquals(Ok(Unit), service.connect(BiedronkaLogin(), REDIRECT))
        assertEquals(null, service.problem())
        service.finishDownload()

        assertEquals(listOf("Milk"), service.products())
    }

    @Test
    fun disconnect_duringADownload_stopsItAndKeepsTheReceipts() = runTest {
        connected()
        receipts["2"] = BREAD
        receipts["3"] = MILK
        val secondAsked = CountDownLatch(1)
        val disconnected = CountDownLatch(1)
        answer = {
            if (it.path == "/v8/transactions/2/") {
                secondAsked.countDown()
                disconnected.await(10, TimeUnit.SECONDS)
            }
            receiptsOfTheShop(it)
        }
        val service = service()

        service.download()
        secondAsked.await(10, TimeUnit.SECONDS)
        val download = scope.coroutineContext[Job]!!.children.single()
        service.disconnect()
        disconnected.countDown()
        download.join()

        assertEquals(null, repository.observe().first())
        assertEquals("/v8/transactions/2/", shop.requests.last().path)
        assertEquals(listOf("Milk"), service.products())

        now = opened + 5.minutes
        val requests = shop.requests.size
        service.openApp()
        service.download()
        service.finishDownload()
        assertEquals(requests, shop.requests.size)
    }

    @Test
    fun phoneFull_isAProblemAndDoesNotCrashTheApp() = runTest {
        connected()
        eventStore.isWriteFailing = true
        val service = service()

        service.openApp()

        assertEquals(ShopProblem.ShopNotWorking, service.problem())
    }

    private fun receiptsOfTheShop(request: Request): Answer {
        if (request.path == "/v8/transactions/?page=1") {
            val newestFirst = receipts.keys.reversed().joinToString { """{"id": "$it"}""" }
            return Answer(200, """{"transactions": [$newestFirst], "page_count": 1}""")
        }
        if (request.path == "/v7/transactions/archived/?page=1")
            return Answer(200, """{"transactions": [], "page_count": 0}""")
        val id = request.path.removePrefix("/v8/transactions/").removeSuffix("/")
        return receipts[id]?.let { Answer(200, it) } ?: Answer(400)
    }

    private suspend fun BiedronkaReceiptService.openApp() {
        downloadIfDue()
        finishDownload()
    }

    private suspend fun BiedronkaReceiptService.finishDownload() {
        val _ = isDownloading.first { !it }
    }

    private suspend fun BiedronkaReceiptService.problem() = observeConnection().first()?.problem

    private suspend fun BiedronkaReceiptService.products() =
        observeReceipts().first().flatMap { it.receipt!!.lines }.map { it.name }

    private suspend fun connected() = repository.update {
        BiedronkaTokens("access", "refresh").encrypt(ReversingCrypto)
    }

    private fun service(client: HttpClient = this.client): BiedronkaReceiptService {
        val connection =
            BiedronkaConnectionService(
                BiedronkaApi(client, shop.address, shop.address),
                repository,
                ReversingCrypto,
                Logger,
            )
        return BiedronkaReceiptService(
            connection,
            repository,
            BiedronkaReceiptDownloader(connection),
            eventStore,
            InMemoryEventNotifier(),
            scope,
            object : Clock {
                override fun now() = now
            },
            Logger,
        )
    }

    private companion object {
        const val REDIRECT = "app://cma20.biedronka.pl?code=made.up"
        const val TOKENS = """{"access_token": "new", "refresh_token": "new-refresh"}"""
        const val MILK =
            """{"total_price": 3.0, "items":
                [{"name": "Milk", "quantity": 1, "total_price_without_discount": 3.0}]}"""
        const val BREAD =
            """{"total_price": 5.0, "items":
                [{"name": "Bread", "quantity": 1, "total_price_without_discount": 5.0}]}"""
    }
}
