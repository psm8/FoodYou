package io.github.psm8.kcalibi.shopreceipts

import androidx.datastore.preferences.core.emptyPreferences
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import io.github.psm8.kcalibi.assumedeating.FakeEventStore
import io.github.psm8.kcalibi.fakes.InMemoryPreferences
import io.github.psm8.kcalibi.fakes.failingHttpClient
import io.ktor.client.HttpClient
import java.io.IOException
import java.net.UnknownHostException
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest

/** All receipts here are made up. */
class BiedronkaReceiptServiceTest {
    private val opened = Instant.parse("2026-01-10T18:00:00Z")
    private var now = opened

    private val eventStore = FakeEventStore()
    private val preferences = InMemoryPreferences()
    private val repository = BiedronkaConnectionRepository(preferences)
    private val client = biedronkaHttpClient()
    /** What would end the app. */
    private val crashes = CopyOnWriteArrayList<Throwable>()
    // Like the scope of the app.
    private val scope =
        CoroutineScope(
            Dispatchers.Default +
                SupervisorJob() +
                CoroutineExceptionHandler { _, crash -> crashes += crash }
        )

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
        assertEquals(ShopProblem.ShopNotWorking, problem())

        answer = ::receiptsOfTheShop
        service.openApp()
        assertEquals(1, shop.requests.size)

        now = opened + 5.minutes
        service.openApp()
        assertEquals(null, problem())
        assertEquals(listOf("Milk"), service.products())
    }

    @Test
    fun openedAgain_afterThePhoneWasOffline_asksTheShopAtOnce() = runTest {
        connected()
        val offline = service(failingHttpClient(UnknownHostException()))
        offline.openApp()
        assertEquals(ShopProblem.NoConnection, problem())

        val service = service()
        service.openApp()

        assertEquals(null, problem())
        assertEquals(listOf("Milk"), service.products())
    }

    @Test
    fun openedAgain_afterTheConnectionBroke_waits5Minutes() = runTest {
        connected()
        val broken = service(failingHttpClient(IOException("timeout")))
        broken.openApp()
        assertEquals(ShopProblem.NoConnection, problem())

        val service = service()
        service.openApp()
        assertEquals(0, shop.requests.size)

        now = opened + 5.minutes
        service.openApp()
        assertEquals(listOf("Milk"), service.products())
    }

    @Test
    fun openedAgain_afterTheAppWasKilledDuringACheck_waits5Minutes() = runTest {
        connected()
        val asked = CountDownLatch(1)
        val killed = CountDownLatch(1)
        answer = {
            asked.countDown()
            killed.await(10, TimeUnit.SECONDS)
            receiptsOfTheShop(it)
        }
        val app = CoroutineScope(Dispatchers.Default)
        service(scope = app).downloadIfDue()
        asked.await(10, TimeUnit.SECONDS)
        app.coroutineContext[Job]!!.cancelAndJoin()
        killed.countDown()

        service().openApp()

        assertEquals(1, shop.requests.size)
    }

    @Test
    fun problem_isSaidUntilTheNextCheckHasWorked() = runTest {
        connected()
        val service = service()
        answer = { Answer(503) }
        service.checkNow()
        var problemDuringTheCheck: ShopProblem? = null
        answer = {
            problemDuringTheCheck = runBlocking { problem() }
            receiptsOfTheShop(it)
        }

        service.checkNow()

        assertEquals(ShopProblem.ShopNotWorking, problemDuringTheCheck)
        assertEquals(null, problem())
    }

    @Test
    fun accountWithoutReceipts_isNoProblem() = runTest {
        connected()
        receipts.clear()

        service().openApp()

        assertEquals(null, problem())
        // Nor is anything offered.
        assertEquals(emptyList(), eventStore.writes.flatten())
    }

    @Test
    fun askedByTheUser_doesNotWait5Minutes() = runTest {
        connected()
        val service = service()
        service.openApp()

        receipts["2"] = BREAD
        service.checkNow()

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
        assertEquals(1, eventStore.writes.flatten().count { it is ReceiptDownloadedEvent })
    }

    @Test
    fun receiptInAnUnknownForm_isKeptUnchangedAndNotDownloadedAgain() = runTest {
        connected()
        receipts["1"] = UNKNOWN
        val service = service()

        service.openApp()
        now = opened + 5.minutes
        service.openApp()
        assertEquals(ShopProblem.ShopNotWorking, problem())

        val id = ReceiptId(Shop.Biedronka, "1")
        assertEquals(
            listOf(ReceiptDownloadedEvent(id, UNKNOWN, connectedAt = opened)),
            eventStore.writes.flatten(),
        )
        assertEquals(1, shop.requests.count { it.path == "/v8/transactions/1/" })
        assertEquals(
            listOf(StoredReceipt(id, null, isNew = false)),
            service.observeReceipts().first(),
        )

        receipts["2"] = MILK
        now = opened + 10.minutes
        service.openApp()
        assertEquals(null, problem())
    }

    @Test
    fun maintenancePageInsteadOfAReceipt_isNotKeptAndTheReceiptArrivesLater() = runTest {
        connected()
        val service = service()
        val error = """{"code": 503, "message": "maintenance"}"""
        for (page in listOf("<html>We will be back</html>", "[]", error)) {
            receipts["1"] = page
            service.checkNow()

            assertEquals(ShopProblem.ShopNotWorking, problem())
            assertEquals(emptyList(), eventStore.writes.flatten())
        }

        receipts["1"] = MILK
        service.checkNow()
        assertEquals(listOf("Milk"), service.products())
    }

    @Test
    fun receiptNotSent_isAskedForAgainAfterItLeftTheListsUntilItArrives() = runTest {
        connected()
        receipts["2"] = BREAD
        val service = service()
        answer = {
            if (it.path == "/v8/transactions/1/") Answer(500) else receiptsOfTheShop(it)
        }
        service.openApp()
        assertEquals(listOf("Bread"), service.products())
        assertEquals(null, problem())

        // By now the shop only has it as an archived one.
        val milk = receipts.remove("1")!!
        answer = {
            when (it.path) {
                "/v8/transactions/1/" -> Answer(404)
                "/v7/transactions/1/" -> Answer(200, milk)
                else -> receiptsOfTheShop(it)
            }
        }
        now = opened + 5.minutes
        service.openApp()
        assertEquals(listOf("Bread", "Milk"), service.products())

        val requests = shop.requests.size
        now = opened + 10.minutes
        service.openApp()
        assertEquals(
            listOf("/v8/transactions/?page=1"),
            shop.requests.drop(requests).map { it.path },
        )
    }

    @Test
    fun newestReceiptNotSent_isAProblemUntilItOrANewerOneArrives() = runTest {
        connected()
        val service = service()
        receipts["2"] = BREAD
        var notSent = "2"
        answer = {
            if (it.path == "/v8/transactions/$notSent/") Answer(500) else receiptsOfTheShop(it)
        }
        service.checkNow()
        assertEquals(ShopProblem.ShopNotWorking, problem())
        service.checkNow()
        assertEquals(ShopProblem.ShopNotWorking, problem())

        receipts["3"] = MILK
        service.checkNow()
        assertEquals(null, problem())

        receipts["4"] = MILK
        notSent = "4"
        service.checkNow()
        notSent = "none"
        service.checkNow()
        assertEquals(null, problem())
    }

    @Test
    fun newestReceiptMissing_andTheShopFailsAtAnOlderMissingOne_isAProblem() = runTest {
        connected()
        val service = service()
        service.checkNow()
        receipts["2"] = BREAD
        for (status in listOf(403, 429, 503)) {
            repository.update { it?.copy(missing = linkedSetOf("0", "2"), problem = null) }
            answer = {
                if (it.path == "/v8/transactions/0/") Answer(status) else receiptsOfTheShop(it)
            }

            service.checkNow()

            assertEquals("/v8/transactions/0/", shop.requests.last().path)
            assertEquals(ShopProblem.ShopNotWorking, problem())
        }
    }

    @Test
    fun receiptNotSent_arrivesLate_doesNotChangeWhatIsSaidAboutTheNewestOne() = runTest {
        connected()
        val service = service()
        var notSent = "1"
        answer = {
            if (it.path == "/v8/transactions/$notSent/") Answer(500) else receiptsOfTheShop(it)
        }
        receipts["1"] = UNKNOWN
        receipts["2"] = BREAD
        service.checkNow()
        notSent = "none"
        service.checkNow()
        assertEquals(listOf("2", "1"), service.observeReceipts().first().map { it.id.number })
        assertEquals(null, problem())

        notSent = "3"
        receipts["3"] = MILK
        receipts["4"] = UNKNOWN
        service.checkNow()
        notSent = "none"
        service.checkNow()
        assertEquals("3", service.observeReceipts().first().last().id.number)
        assertEquals(ShopProblem.ShopNotWorking, problem())
    }

    @Test
    fun receiptNotSent_isForgottenWhenStoredEvenIfTheAppWasKilledInBetween() = runTest {
        connected()
        val service = service()
        service.checkNow()
        repository.update { it?.copy(missing = setOf("1")) }
        val requests = shop.requests.size

        service.checkNow()

        assertEquals(emptySet(), repository.observe().first()?.missing)
        assertEquals(1, shop.requests.size - requests)
    }

    @Test
    fun receiptNotSent_isForgottenWhenTheUserDisconnects() = runTest {
        connected()
        receipts["2"] = BREAD
        answer = {
            if (it.path == "/v8/transactions/1/") Answer(500) else receiptsOfTheShop(it)
        }
        val service = service()
        service.openApp()

        service.disconnect()

        assertEquals(emptyPreferences(), preferences.data.value)
    }

    @Test
    fun loginExpired_isSaidUntilTheUserLogsInAgain_andMissedReceiptsArrive() = runTest {
        connected()
        val service = service()
        answer = { if (it.path == TOKEN_PATH) Answer(400) else Answer(401) }
        service.openApp()
        assertEquals(ShopProblem.LoginExpired, problem())

        answer = {
            if (it.path == TOKEN_PATH) Answer(200, TOKENS) else receiptsOfTheShop(it)
        }
        assertEquals(Ok(Unit), service.connect(BiedronkaLogin(), REDIRECT))
        assertEquals(null, problem())
        service.finishDownload()

        assertEquals(listOf("Milk"), service.products())
    }

    @Test
    fun connectAgain_duringADownload_stopsItAndDownloadsWithTheNewLogin() = runTest {
        connected()
        val asked = CountDownLatch(1)
        val connected = CountDownLatch(1)
        answer = {
            when {
                it.path == TOKEN_PATH -> Answer(200, TOKENS)
                it.authorization == "Bearer new" -> receiptsOfTheShop(it)
                else -> {
                    asked.countDown()
                    connected.await(10, TimeUnit.SECONDS)
                    Answer(503)
                }
            }
        }
        val service = service()

        service.download()
        asked.await(10, TimeUnit.SECONDS)
        assertEquals(Ok(Unit), service.connect(BiedronkaLogin(), REDIRECT))
        connected.countDown()
        service.finishDownload()

        assertEquals(null, problem())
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
        service.checkNow()
        assertEquals(requests, shop.requests.size)
    }

    @Test
    fun phoneFull_isAProblemAndDoesNotCrashTheAppOrLogTheMessage() = runTest {
        connected()
        eventStore.isWriteFailing = true
        val log = RecordingLogWriter()

        service(logger = log.logger).openApp()

        assertEquals(ShopProblem.ShopNotWorking, problem())
        // Its message could hold a receipt.
        assertEquals(1, log.logged.size)
        assertEquals(emptyList(), log.logged.filter { "The disk is full" in it })
        assertEquals(emptyList(), crashes)
    }

    @Test
    fun phoneFull_settingsCannotBeSaved_doesNotCrashTheApp() = runTest {
        connected()
        preferences.isWriteFailing = true
        val service = service()

        service.openApp()
        service.disconnect()
        assertEquals(emptyList(), crashes)

        preferences.isWriteFailing = false
        service.openApp()
        assertEquals(listOf("Milk"), service.products())
    }

    @Test
    fun firstConnection_onlyWhatIsBoughtAfterItIsNew_alsoWhenOlderReceiptsArriveLater() = runTest {
        connected()
        receipts["2"] = BREAD
        val service = service()
        answer = {
            if (it.path == "/v8/transactions/1/") Answer(500) else receiptsOfTheShop(it)
        }
        service.openApp()

        answer = ::receiptsOfTheShop
        receipts["3"] = LATER
        now = opened + 2.hours
        service.openApp()

        assertEquals(mapOf("2" to false, "1" to false, "3" to true), service.isNew())
    }

    @Test
    fun connectedAt_staysWhenLoggingInAgainButNotAfterDisconnecting() = runTest {
        connected()
        val service = service()
        service.openApp()
        answer = {
            if (it.path == TOKEN_PATH) Answer(200, TOKENS) else receiptsOfTheShop(it)
        }

        now = opened + 1.hours
        assertEquals(Ok(Unit), service.connect(BiedronkaLogin(), REDIRECT))
        service.finishDownload()
        assertEquals(opened, repository.observe().first()?.connectedAt)

        service.disconnect()
        assertEquals(Ok(Unit), service.connect(BiedronkaLogin(), REDIRECT))
        service.finishDownload()
        assertEquals(now, repository.observe().first()?.connectedAt)
    }

    @Test
    fun firstCheck_offersTheLast7DaysButNeitherOlderNorNewReceipts() = runTest {
        connected()
        receipts.clear()
        receipts["1"] = receiptOf("2026-01-02T12:00:00Z")
        receipts["2"] = receiptOf("2026-01-03T12:00:00Z")
        receipts["3"] = UNKNOWN
        receipts["4"] = BREAD
        receipts["5"] = LATER
        now = opened + 2.hours
        repository.update { it?.copy(connectedAt = opened) }

        val service = service()
        service.openApp()

        val asBought = ReceiptOffer.Open(isCountedAsToday = false)
        assertEquals(
            mapOf("1" to null, "2" to asBought, "3" to null, "4" to asBought, "5" to null),
            service.offers(),
        )
        assertEquals(true, service.isNew()["5"])
    }

    @Test
    fun nothingBoughtIn7DaysWhereThePhoneIs_countsFromTheAnswer() = runTest {
        val zoneOfThisComputer = TimeZone.getDefault()
        try {
            connected()
            receipts["1"] = receiptOf("2026-01-03T12:00:00Z")
            // There it is 11 January already.
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Auckland"))
            val service = service()

            service.openApp()

            assertEquals(
                mapOf("1" to ReceiptOffer.Open(isCountedAsToday = true)),
                service.offers(),
            )

            now = opened + 24.hours
            service.choose(chosen = setOf("1"))
            assertEquals(
                mapOf<String, ReceiptOffer?>("1" to ReceiptOffer.Chosen(countedAsBoughtAt = now)),
                service.offers(),
            )
        } finally {
            TimeZone.setDefault(zoneOfThisComputer)
        }
    }

    @Test
    fun firstCheckThatFailsHalfway_offersNothingUntilOneHasWorked() = runTest {
        connected()
        receipts["1"] = receiptOf("2025-12-01T12:00:00Z")
        receipts["2"] = BREAD
        val service = service()
        for (status in listOf(401, 429, 503)) {
            answer = {
                if (it.path == "/v8/transactions/2/" || it.path == TOKEN_PATH) Answer(status)
                else receiptsOfTheShop(it)
            }
            service.checkNow()
            assertEquals(mapOf<String, ReceiptOffer?>("1" to null), service.offers())
        }

        answer = ::receiptsOfTheShop
        service.checkNow()

        assertEquals(
            mapOf("1" to null, "2" to ReceiptOffer.Open(isCountedAsToday = false)),
            service.offers(),
        )
    }

    @Test
    fun receiptNotSent_doesNotHoldUpTheOfferAndIsOfferedWhenItArrives() = runTest {
        connected()
        receipts["2"] = BREAD
        val service = service()
        answer = {
            if (it.path == "/v8/transactions/2/") Answer(500) else receiptsOfTheShop(it)
        }
        service.checkNow()
        val asBought = ReceiptOffer.Open(isCountedAsToday = false)
        assertEquals(mapOf<String, ReceiptOffer?>("1" to asBought), service.offers())
        service.choose(notChosen = setOf("1"))

        answer = ::receiptsOfTheShop
        service.checkNow()

        assertEquals(mapOf("1" to ReceiptOffer.NotChosen, "2" to asBought), service.offers())
    }

    @Test
    fun answeredOffer_isNotRepeated_afterARestartANewLoginOrConnectingAgain() = runTest {
        connected()
        receipts["2"] = BREAD
        service().run {
            openApp()
            choose(chosen = setOf("1"), notChosen = setOf("2"))
        }
        val answered =
            mapOf(
                "1" to ReceiptOffer.Chosen(countedAsBoughtAt = null),
                "2" to ReceiptOffer.NotChosen,
            )
        answer = {
            if (it.path == TOKEN_PATH) Answer(200, TOKENS) else receiptsOfTheShop(it)
        }

        val service = service()
        service.checkNow()
        assertEquals(answered, service.offers())

        service.connectAgain()
        assertEquals(answered, service.offers())

        // Long enough for the receipts to be older than 7 days.
        now = opened + 24.hours * 20
        service.disconnect()
        service.connectAgain()
        assertEquals(answered, service.offers())
    }

    @Test
    fun connectedAgain_offersWhatWasBoughtInBetween() = runTest {
        connected()
        val service = service()
        service.openApp()
        service.choose(notChosen = setOf("1"))
        service.disconnect()
        answer = {
            if (it.path == TOKEN_PATH) Answer(200, TOKENS) else receiptsOfTheShop(it)
        }
        receipts["2"] = LATER
        now = opened + 24.hours

        service.connectAgain()

        assertEquals(
            mapOf(
                "1" to ReceiptOffer.NotChosen,
                "2" to ReceiptOffer.Open(isCountedAsToday = false),
            ),
            service.offers(),
        )
    }

    @Test
    fun askBeforeAdding_isFixedForANewReceiptWhenItArrives() = runTest {
        connected()
        val service = service()
        service.openApp()
        suspend fun arrives(number: String) {
            receipts[number] = receiptOf("2026-01-11T09:00:00")
            service.checkNow()
        }

        arrives("2")
        service.turnAskBeforeAdding(on = true)
        arrives("3")
        service.turnAskBeforeAdding(on = false)
        arrives("4")

        assertEquals(
            mapOf("1" to false, "2" to false, "3" to true, "4" to false),
            service.observeReceipts().first().associate { it.id.number to it.needsConfirmation },
        )
    }

    @Test
    fun askBeforeAdding_turnedOnDuringADownload_countsForTheReceiptsStillToCome() = runTest {
        connected()
        val service = service()
        service.openApp()
        for (number in listOf("2", "3")) receipts[number] = receiptOf("2026-01-11T09:00:00")
        answer = {
            if (it.path == "/v8/transactions/3/")
                runBlocking { ReceiptSettingsRepository(preferences).setAskBeforeAdding(true) }
            receiptsOfTheShop(it)
        }

        service.checkNow()

        assertEquals(
            mapOf("1" to false, "2" to false, "3" to true),
            service.observeReceipts().first().associate { it.id.number to it.needsConfirmation },
        )
    }

    @Test
    fun disconnect_keepsAskBeforeAdding() = runTest {
        connected()
        val service = service()
        service.turnAskBeforeAdding(on = true)

        service.disconnect()

        assertEquals(true, service.observeAskBeforeAdding().first())
    }

    @Test
    fun choosingTwiceAtOnce_isStoredOnce() = runTest {
        connected()
        service().openApp()
        val service = service(scope = backgroundScope)
        val receipt = setOf(ReceiptId(Shop.Biedronka, "1"))

        service.chooseOffered(receipt, emptySet())
        service.chooseOffered(emptySet(), receipt)
        testScheduler.runCurrent()

        assertEquals(
            1,
            eventStore.writes.flatten().count { it is OfferedReceiptsChosenEvent },
        )
        assertEquals(
            mapOf<String, ReceiptOffer?>("1" to ReceiptOffer.Chosen(countedAsBoughtAt = null)),
            service.offers(),
        )
    }

    @Test
    fun phoneFull_theAnswerIsLostButTheOfferStays() = runTest {
        connected()
        val service = service()
        service.openApp()
        eventStore.isWriteFailing = true

        service.choose(chosen = setOf("1"))

        assertEquals(emptyList(), crashes)
        assertEquals(
            mapOf<String, ReceiptOffer?>("1" to ReceiptOffer.Open(isCountedAsToday = false)),
            service.offers(),
        )
    }

    private suspend fun BiedronkaReceiptService.offers(): Map<String, ReceiptOffer?> =
        observeReceipts().first().associate { it.id.number to it.offer }

    private suspend fun BiedronkaReceiptService.choose(
        chosen: Set<String> = emptySet(),
        notChosen: Set<String> = emptySet(),
    ) {
        fun Set<String>.ids() = map { ReceiptId(Shop.Biedronka, it) }.toSet()
        chooseOffered(chosen.ids(), notChosen.ids())
        scope.coroutineContext[Job]!!.children.forEach { it.join() }
    }

    private suspend fun BiedronkaReceiptService.turnAskBeforeAdding(on: Boolean) {
        setAskBeforeAdding(on)
        scope.coroutineContext[Job]!!.children.forEach { it.join() }
    }

    private suspend fun BiedronkaReceiptService.connectAgain() {
        assertEquals(Ok(Unit), connect(BiedronkaLogin(), REDIRECT))
        finishDownload()
    }

    private fun receiptOf(date: String) =
        """{"date": "$date", "total_price": 3.0, "items":
            [{"name": "Milk", "quantity": 1, "total_price_without_discount": 3.0}]}"""

    private suspend fun BiedronkaReceiptService.isNew() =
        observeReceipts().first().associate { it.id.number to it.isNew }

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

    private suspend fun BiedronkaReceiptService.checkNow() {
        download()
        finishDownload()
    }

    private suspend fun BiedronkaReceiptService.finishDownload() {
        val _ = isDownloading.first { !it }
    }

    private suspend fun problem() = repository.observe().first()?.problem

    private suspend fun BiedronkaReceiptService.products() =
        observeReceipts().first().flatMap { it.receipt!!.lines }.map { it.name }

    private suspend fun connected() = repository.connect()

    private fun service(
        client: HttpClient = this.client,
        scope: CoroutineScope = this.scope,
        logger: Logger = Logger,
    ): BiedronkaReceiptService {
        val connection = shop.connectionService(client, repository)
        return BiedronkaReceiptService(
            connection,
            repository,
            ReceiptSettingsRepository(preferences),
            BiedronkaReceiptDownloader(connection),
            eventStore,
            InMemoryEventNotifier(),
            scope,
            object : Clock {
                override fun now() = now
            },
            logger,
        )
    }

    private companion object {
        const val TOKENS = """{"access_token": "new", "refresh_token": "new-refresh"}"""
        const val UNKNOWN = """{"form":  "new", "produkty": [{"śmietana": 1.50}]}"""
        const val MILK =
            """{"date": "2026-01-09T10:00:00Z", "total_price": 3.0, "items":
                [{"name": "Milk", "quantity": 1, "total_price_without_discount": 3.0}]}"""
        const val LATER =
            """{"date": "2026-01-10T19:00:00Z", "total_price": 5.0, "items":
                [{"name": "Bread", "quantity": 1, "total_price_without_discount": 5.0}]}"""
        const val BREAD =
            """{"date": "2026-01-10T10:00:00Z", "total_price": 5.0, "items":
                [{"name": "Bread", "quantity": 1, "total_price_without_discount": 5.0}]}"""
    }
}
