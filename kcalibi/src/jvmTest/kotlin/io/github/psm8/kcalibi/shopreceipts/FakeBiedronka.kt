package io.github.psm8.kcalibi.shopreceipts

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.StaticConfig
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.psm8.kcalibi.fakes.ReversingCrypto
import io.ktor.client.HttpClient
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/** Where the shop's page sends the user after a login. */
internal const val REDIRECT = "app://cma20.biedronka.pl?code=made.up"

internal suspend fun BiedronkaConnectionRepository.connect(
    access: String = "access",
    refresh: String = "refresh",
) = update { connection(access, refresh) }

internal fun connection(access: String, refresh: String) =
    BiedronkaConnection(BiedronkaTokens(access, refresh).encrypt(ReversingCrypto))

/** Keeps what is written to the [logger]. */
internal class RecordingLogWriter : LogWriter() {
    val logged = CopyOnWriteArrayList<String>()
    val logger = Logger(StaticConfig(logWriterList = listOf(this)))

    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
        logged += "$message $throwable"
    }
}

internal class Answer(
    val status: Int,
    val body: String = "",
    val headers: Map<String, String> = emptyMap(),
)

internal class Request(
    val path: String,
    val authorization: String?,
    val userAgent: String?,
    val body: String,
)

/** Stands in for the shop on this computer. [answer] can block, as each request has a thread. */
internal class FakeBiedronka(private val answer: (Request) -> Answer) : AutoCloseable {
    private val threads = Executors.newCachedThreadPool()
    private val server =
        HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            executor = threads
            createContext("/", ::handle)
            start()
        }

    val address = "http://localhost:${server.address.port}"
    val requests = CopyOnWriteArrayList<Request>()

    /** The requests for new tokens. */
    val tokenRequests
        get() = requests.filter { it.path == TOKEN_PATH }

    /** The other requests. */
    val dataRequests
        get() = requests.filter { it.path != TOKEN_PATH }

    fun connectionService(
        client: HttpClient,
        repository: BiedronkaConnectionRepository,
        crypto: SoftwareCrypto = ReversingCrypto,
        logger: Logger = Logger,
    ) =
        BiedronkaConnectionService(
            BiedronkaApi(client, address, address),
            repository,
            crypto,
            logger,
        )

    private fun handle(exchange: HttpExchange) {
        val request =
            Request(
                path = exchange.requestURI.toString(),
                authorization = exchange.requestHeaders.getFirst("Authorization"),
                userAgent = exchange.requestHeaders.getFirst("User-Agent"),
                body = exchange.requestBody.readBytes().decodeToString(),
            )
        requests += request
        val answer = answer(request)
        answer.headers.forEach { (name, value) -> exchange.responseHeaders.add(name, value) }
        val bytes = answer.body.encodeToByteArray()
        exchange.sendResponseHeaders(
            answer.status,
            if (bytes.isEmpty()) -1 else bytes.size.toLong(),
        )
        exchange.responseBody.use { it.write(bytes) }
    }

    override fun close() {
        server.stop(0)
        threads.shutdownNow()
    }
}
