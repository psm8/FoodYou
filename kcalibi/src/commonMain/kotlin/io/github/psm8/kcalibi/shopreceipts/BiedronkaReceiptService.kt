package io.github.psm8.kcalibi.shopreceipts

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.asEventSink
import com.maksimowiczm.foodyou.common.event.asHandler
import com.maksimowiczm.foodyou.common.load
import com.maksimowiczm.foodyou.common.observe
import com.maksimowiczm.foodyou.common.onSuccess
import com.maksimowiczm.foodyou.common.plus
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The receipts of all shops, because commands for one stream are stored in one write. */
private const val STREAM = "ShopReceipts"

private val CHECK_INTERVAL = 5.minutes

/**
 * Downloads the receipts of Biedronka in the background and keeps them. Only one instance may
 * exist, because it holds the running download.
 */
class BiedronkaReceiptService
internal constructor(
    private val connectionService: BiedronkaConnectionService,
    private val connectionRepository: BiedronkaConnectionRepository,
    private val downloader: BiedronkaReceiptDownloader,
    private val eventStore: EventStore,
    eventNotifier: EventNotifier,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val logger: Logger,
) {
    private val commandHandler =
        receiptDecider.asHandler(eventStore, eventStore + eventNotifier.asEventSink())

    private val running = MutableStateFlow<Job?>(null)

    val isDownloading: Flow<Boolean> = running.map { it != null }

    /** Null when the user has not logged in. */
    fun observeConnection(): Flow<BiedronkaConnection?> = connectionRepository.observe()

    /** Read again each time, so an update of the app can read more of them. */
    fun observeReceipts(): Flow<List<StoredReceipt>> =
        eventStore.observe<ReceiptDownloadedEvent>(STREAM).map { events ->
            events.map { it.read() }
        }

    /** @param redirect where the shop's page sent the user after [login]. */
    suspend fun connect(login: BiedronkaLogin, redirect: String): Result<Unit, BiedronkaError> =
        connectionService.connect(login, redirect).onSuccess {
            // It could still report a problem of the login before.
            stopDownload()
            download()
        }

    /** Keeps the receipts. */
    suspend fun disconnect() {
        stopDownload()
        connectionService.disconnect()
    }

    /** For a user who asks for new receipts. */
    fun download() = start { true }

    /** For the app being opened, which can happen many times in a row. */
    fun downloadIfDue() = start { connection ->
        val checkedAt = connection.checkedAt
        // The clock of the phone can also be set back.
        checkedAt == null || clock.now() - checkedAt !in Duration.ZERO..<CHECK_INTERVAL
    }

    private fun start(isDue: (BiedronkaConnection) -> Boolean) {
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                val connection = connectionRepository.observe().first() ?: return@launch
                if (isDue(connection)) downloadNew()
            }
        if (!running.compareAndSet(null, job)) {
            job.cancel()
            return
        }
        val _ = job.invokeOnCompletion {
            val _ = running.compareAndSet(job, null)
        }
        val _ = job.start()
    }

    private fun stopDownload() {
        running.getAndUpdate { null }?.cancel()
    }

    private suspend fun downloadNew() {
        // Before the first request, so that it counts even if the app is killed on the way.
        connectionRepository.update { it?.copy(checkedAt = clock.now()) }
        val problem = downloadAndStore()?.toShopProblem()
        connectionRepository.update { connection ->
            connection?.copy(
                // The shop was not asked, so the next opening of the app may try again at once.
                checkedAt = connection.checkedAt.takeIf { problem != ShopProblem.NoConnection },
                problem = problem,
            )
        }
    }

    private suspend fun downloadAndStore(): BiedronkaError? =
        try {
            val stored = eventStore.load<ReceiptDownloadedEvent>(STREAM).map { it.receiptId }
            downloader.downloadNew(
                stored.filter { it.shop == Shop.Biedronka }.map { it.number }.toSet()
            ) { number, content ->
                val _ =
                    commandHandler(
                        STREAM,
                        StoreReceipt(ReceiptId(Shop.Biedronka, number), content),
                    )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The rest of the app has to keep working. Only the type is logged, because the message
            // could hold a receipt.
            logger.e { "Could not get the receipts of Biedronka: ${e::class.simpleName}" }
            BiedronkaError.UnknownAnswer
        }
}
