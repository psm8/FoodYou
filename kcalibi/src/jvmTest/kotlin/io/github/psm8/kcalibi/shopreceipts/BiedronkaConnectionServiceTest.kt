package io.github.psm8.kcalibi.shopreceipts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.StaticConfig
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import io.github.psm8.kcalibi.fakes.InMemoryPreferences
import io.github.psm8.kcalibi.fakes.ReversingCrypto
import io.github.psm8.kcalibi.fakes.failingHttpClient
import io.ktor.client.HttpClient
import io.ktor.http.parseQueryString
import java.io.IOException
import java.security.KeyStoreException
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest

class BiedronkaConnectionServiceTest {
    private val loggedInAt = Instant.parse("2026-01-01T10:00:00Z")
    private val nextDay = Instant.parse("2026-01-02T10:00:00Z")

    private val preferences = InMemoryPreferences()
    private val repository = BiedronkaConnectionRepository(preferences)
    private val client = biedronkaHttpClient()
    private var answer: (Request) -> Answer = { Answer(200) }
    private val shop = FakeBiedronka { answer(it) }

    @AfterTest
    fun tearDown() {
        client.close()
        shop.close()
    }

    @Test
    fun connect_redirectWithACode_exchangesItAndKeepsTheLoginEncrypted() = runTest {
        answer = { tokens("access", "refresh") }

        assertEquals(
            Ok(Unit),
            service(now = loggedInAt)
                .connect(BiedronkaLogin("verifier"), "app://cma20.biedronka.pl?code=made.up"),
        )

        val request = shop.requests.single()
        assertEquals(TOKEN_PATH, request.path)
        assertContains(request.userAgent!!, "Mozilla/5.0")
        val fields = parseQueryString(request.body)
        assertEquals("authorization_code", fields["grant_type"])
        assertEquals("made.up", fields["code"])
        assertEquals("verifier", fields["code_verifier"])
        assertEquals("app://cma20.biedronka.pl", fields["redirect_uri"])

        val saved = repository.observe().first()!!
        assertEquals("access".reversed(), saved.accessToken.data.decodeToString())
        assertEquals("refresh", savedRefreshToken())
        assertEquals(loggedInAt to null, saved.connectedAt to saved.refreshedAt)
    }

    @Test
    fun connect_shopRefuses_isRejectedAndKeepsTheOldLogin() = runTest {
        connected()
        answer = { Answer(400, """{"error": "invalid_grant"}""") }

        assertEquals(
            Err(BiedronkaError.LoginRejected),
            service().connect(BiedronkaLogin(), "app://cma20.biedronka.pl?code=late"),
        )
        assertEquals("old-refresh", savedRefreshToken())
    }

    @Test
    fun connect_overAnOlderLogin_replacesTokensAndTimes() = runTest {
        repository.save(
            BiedronkaTokens("old", "old-refresh").encrypt(ReversingCrypto, loggedInAt, loggedInAt)
        )
        answer = { tokens("new", "new-refresh") }

        assertEquals(Ok(Unit), service(now = nextDay).connect(BiedronkaLogin(), REDIRECT))

        val saved = repository.observe().first()!!
        val savedTokens = saved.decrypt(ReversingCrypto)
        assertEquals("new" to "new-refresh", savedTokens.access to savedTokens.refresh)
        assertEquals(nextDay to null, saved.connectedAt to saved.refreshedAt)
    }

    @Test
    fun connect_emptyRefreshToken_isAnUnknownAnswer() = runTest {
        answer = { tokens("access", "") }

        assertEquals(
            Err(BiedronkaError.UnknownAnswer),
            service().connect(BiedronkaLogin(), REDIRECT),
        )
    }

    @Test
    fun connect_phoneFull_saysThatTheLoginIsNotSaved() = runTest {
        answer = { tokens("new", "new-refresh") }

        assertEquals(
            Err(BiedronkaError.LoginNotSaved),
            service(repository = failingToSave(IOException("No space left on device")))
                .connect(BiedronkaLogin(), REDIRECT),
        )
    }

    @Test
    fun refresh_encryptionFails_saysSoWithoutLoggingWhatItWasGiven() = runTest {
        connected()
        answer = { tokens("new", "new-refresh") }
        val crypto =
            object : SoftwareCrypto by ReversingCrypto {
                override fun encrypt(data: ByteArray) =
                    throw KeyStoreException("Cannot encrypt ${data.decodeToString()}")
            }
        val logged = mutableListOf<String>()
        val writer =
            object : LogWriter() {
                override fun log(
                    severity: Severity,
                    message: String,
                    tag: String,
                    throwable: Throwable?,
                ) {
                    logged += "$message $throwable"
                }
            }

        assertEquals(
            Err(BiedronkaError.LoginNotSaved),
            service(crypto = crypto, logger = Logger(StaticConfig(logWriterList = listOf(writer))))
                .refresh(),
        )
        assertEquals(1, logged.size)
        assertEquals(emptyList(), logged.filter { "Cannot encrypt" in it })
    }

    @Test
    fun refresh_cancelledWhileSaving_staysCancelled() = runTest {
        connected()
        answer = { tokens("new", "new-refresh") }
        val service = service(repository = failingToSave(CancellationException()))

        val _ = assertFailsWith<CancellationException> { service.refresh() }
    }

    @Test
    fun refresh_nextDay_replacesBothTokensAndKeepsTheTimeOfTheLogin() = runTest {
        connected()
        answer = { tokens("new", "new-refresh") }

        assertEquals(Ok(Unit), service(now = nextDay).refresh())

        assertEquals("old-refresh", parseQueryString(shop.requests.single().body)["refresh_token"])
        val saved = repository.observe().first()!!
        assertEquals("new-refresh", savedRefreshToken())
        assertEquals(loggedInAt to nextDay, saved.connectedAt to saved.refreshedAt)
    }

    @Test
    fun refresh_noNewRefreshToken_keepsTheOldOne() = runTest {
        connected()
        answer = { Answer(200, """{"access_token": "new"}""") }

        assertEquals(Ok(Unit), service().refresh())

        val saved = repository.observe().first()!!.decrypt(ReversingCrypto)
        assertEquals("new" to "old-refresh", saved.access to saved.refresh)

        answer = { tokens("newer", "") }
        assertEquals(Ok(Unit), service().refresh())
        assertEquals(saved.refresh.reversed(), savedRefreshTokenAsStored())
    }

    @Test
    fun refresh_malformedContentType_stillSavesTheNewToken() = runTest {
        connected()
        val malformed = mapOf("Content-Type" to "json")
        answer = { Answer(200, tokens("new", "new-refresh").body, malformed) }

        assertEquals(Ok(Unit), service().refresh())
        assertEquals("new-refresh", savedRefreshToken())
    }

    @Test
    fun get_malformedContentType_isReadAnyway() = runTest {
        connected()
        val malformed = mapOf("Content-Type" to "json")
        answer = { Answer(200, "masło", malformed) }
        assertEquals(Ok("masło"), service().get("transactions/"))

        answer = {
            if (it.userAgent == "Android/3.0") Answer(200) else Answer(426, "Use 3.0", malformed)
        }
        assertEquals(Ok(""), service().get("transactions/"))
    }

    @Test
    fun get_loginEncryptedWithAnotherKey_isNotConnected() = runTest {
        repository.save(
            BiedronkaConnection(
                SoftwareEncrypted(byteArrayOf()),
                SoftwareEncrypted(byteArrayOf()),
                loggedInAt,
                refreshedAt = null,
            )
        )

        assertEquals(Err(BiedronkaError.NotConnected), service().get("transactions/"))
    }

    @Test
    fun connectAndRefresh_screenLeftBeforeTheAnswer_stillSaveTheNewToken() = runTest {
        for (changeTokens in tokenChanges) {
            connected()
            val asked = CountDownLatch(1)
            val left = CountDownLatch(1)
            answer = {
                asked.countDown()
                left.await(10, TimeUnit.SECONDS)
                tokens("new", "new-refresh")
            }

            val changing =
                launch(Dispatchers.IO) {
                    val _ = changeTokens(service())
                }
            asked.await(10, TimeUnit.SECONDS)
            changing.cancel()
            left.countDown()
            changing.join()

            assertEquals("new-refresh", savedRefreshToken())
        }
    }

    @Test
    fun refresh_whileNewTokensAreSaved_waitsAndSendsTheNewOne() = runTest {
        for (changeTokens in tokenChanges) {
            connected()
            answer = { tokens("new", "new-refresh") }
            lateinit var service: BiedronkaConnectionService
            var second: Job? = null
            val storage =
                object : DataStore<Preferences> by preferences {
                    override suspend fun updateData(
                        transform: suspend (t: Preferences) -> Preferences
                    ): Preferences {
                        // Runs at once, up to where it has to wait.
                        if (second == null)
                            second =
                                launch(start = CoroutineStart.UNDISPATCHED) {
                                    val _ = service.refresh()
                                }
                        return preferences.updateData(transform)
                    }
                }
            service = service(repository = BiedronkaConnectionRepository(storage))

            assertEquals(Ok(Unit), changeTokens(service))
            second!!.join()

            val sent = parseQueryString(shop.requests.last().body)
            assertEquals("new-refresh", sent["refresh_token"])
        }
    }

    @Test
    fun get_loginNoLongerValid_savesTheNewTokenBeforeItAsksAgain() = runTest {
        connected()
        var savedAtSecondRequest: String? = null
        answer = {
            when {
                it.path == TOKEN_PATH -> tokens("new", "new-refresh")
                it.authorization == "Bearer new" -> {
                    savedAtSecondRequest = runBlocking { savedRefreshToken() }
                    Answer(200, "receipts")
                }
                else -> Answer(401)
            }
        }

        assertEquals(Ok("receipts"), service().get("transactions/"))

        assertEquals("new-refresh", savedAtSecondRequest)
        assertEquals(1, shop.tokenRequests.size)
    }

    @Test
    fun get_rejectedAlsoAfterTheRefresh_refreshesOnlyOnce() = runTest {
        connected()
        answer = { if (it.path == TOKEN_PATH) tokens("new", "new-refresh") else Answer(401) }

        assertEquals(Err(BiedronkaError.LoginRejected), service().get("transactions/"))

        assertEquals(1, shop.tokenRequests.size)
        assertEquals(2, shop.dataRequests.size)
    }

    @Test
    fun get_twoRequestsRejectedAtOnce_refreshOnce() = runTest {
        connected()
        val bothRejected = CountDownLatch(2)
        answer = {
            when {
                it.path == TOKEN_PATH -> tokens("new", "new-refresh")
                it.authorization == "Bearer new" -> Answer(200, "receipts")
                else -> {
                    bothRejected.countDown()
                    bothRejected.await(10, TimeUnit.SECONDS)
                    Answer(401)
                }
            }
        }
        val service = service()

        val answers = List(2) { async(Dispatchers.IO) { service.get("transactions/") } }.awaitAll()

        assertEquals(listOf(Ok("receipts"), Ok("receipts")), answers)
        assertEquals(1, shop.tokenRequests.size)
    }

    @Test
    fun get_appVersionTooOld_repeatsOnceWithTheVersionTheShopNames() = runTest {
        connected()
        val service = service()
        val header = mapOf("min-supported-version-android" to "2.60.1")
        answer = { if (it.userAgent == "Android/2.60.1") Answer(200) else Answer(426, "", header) }
        assertEquals(Ok(""), service.get("transactions/"))

        answer = { if (it.userAgent == "Android/3.0") Answer(200) else Answer(426, "Use 3.0 now") }
        assertEquals(Ok(""), service.get("transactions/"))

        assertEquals(
            listOf("Android/2.60.1", "Android/2.60.1", "Android/3.0"),
            shop.requests.drop(1).map { it.userAgent },
        )

        answer = { Answer(426, "Use 4.0 now") }
        assertEquals(Err(BiedronkaError.HttpStatus(426)), service.get("transactions/"))
        assertEquals(6, shop.requests.size)
    }

    @Test
    fun get_failures_areToldApart() = runTest {
        assertEquals(Err(BiedronkaError.NotConnected), service().get("transactions/"))

        connected()
        answer = { Answer(403, "<html>Are you human?</html>") }
        assertEquals(Err(BiedronkaError.BlockedByBotProtection), service().get("transactions/"))
        answer = { Answer(500) }
        assertEquals(Err(BiedronkaError.HttpStatus(500)), service().get("transactions/"))
        assertEquals(
            Err(BiedronkaError.NoConnection),
            service(failingHttpClient(IOException("offline"))).get("transactions/"),
        )
    }

    @Test
    fun refresh_failures_areToldApartAndKeepTheLogin() = runTest {
        connected()
        answer = { Answer(400, """{"error": "invalid_grant"}""") }
        assertEquals(Err(BiedronkaError.LoginRejected), service().refresh())
        answer = { Answer(403) }
        assertEquals(Err(BiedronkaError.BlockedByBotProtection), service().refresh())
        answer = { Answer(200, "<html>Are you human?</html>") }
        assertEquals(Err(BiedronkaError.UnknownAnswer), service().refresh())
        answer = { tokens("""line\nbreak""", "new-refresh") }
        assertEquals(Err(BiedronkaError.UnknownAnswer), service().refresh())
        answer = { tokens("", "new-refresh") }
        assertEquals(Err(BiedronkaError.UnknownAnswer), service().refresh())

        assertEquals("old-refresh", savedRefreshToken())
    }

    @Test
    fun get_redirect_doesNotSendTheLoginThere() = runTest {
        connected()
        answer = {
            if (it.path == "/elsewhere") Answer(200)
            else Answer(302, headers = mapOf("Location" to "${shop.address}/elsewhere"))
        }

        assertEquals(Err(BiedronkaError.HttpStatus(302)), service().get("transactions/"))
        assertEquals(1, shop.requests.size)
    }

    private val tokenChanges =
        listOf<suspend (BiedronkaConnectionService) -> Result<Unit, BiedronkaError>>(
            { it.connect(BiedronkaLogin(), REDIRECT) },
            { it.refresh() },
        )

    private suspend fun connected() =
        repository.save(
            BiedronkaTokens("old", "old-refresh").encrypt(ReversingCrypto, loggedInAt, null)
        )

    private suspend fun savedRefreshToken() =
        repository.observe().first()?.decrypt(ReversingCrypto)?.refresh

    private suspend fun savedRefreshTokenAsStored() =
        repository.observe().first()?.refreshToken?.data?.decodeToString()

    private fun tokens(access: String, refresh: String) =
        Answer(200, """{"access_token": "$access", "refresh_token": "$refresh", "scope": "x"}""")

    private fun failingToSave(error: Exception) =
        BiedronkaConnectionRepository(
            object : DataStore<Preferences> by preferences {
                override suspend fun updateData(
                    transform: suspend (t: Preferences) -> Preferences
                ) = throw error
            }
        )

    private fun service(
        client: HttpClient = this.client,
        now: Instant = nextDay,
        repository: BiedronkaConnectionRepository = this.repository,
        crypto: SoftwareCrypto = ReversingCrypto,
        logger: Logger = Logger,
    ) =
        BiedronkaConnectionService(
            BiedronkaApi(client, shop.address, shop.address),
            repository,
            crypto,
            object : Clock {
                override fun now() = now
            },
            logger,
        )

    private companion object {
        const val REDIRECT = "app://cma20.biedronka.pl?code=made.up"
    }
}
