package io.github.psm8.kcalibi.shopreceipts

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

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
