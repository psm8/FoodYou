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
import kotlin.time.Instant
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

/** One for all shops, because their receipts are shown together. */
internal const val RECEIPTS_STREAM = "ShopReceipts"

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

    /** Read again each time, so an update of the app can read more of them. */
    fun observeReceipts(): Flow<List<StoredReceipt>> =
        eventStore.observe<ReceiptDownloadedEvent>(RECEIPTS_STREAM).map { events ->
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
        // When it fails, the user still sees the shop connected.
        val _ = connectionService.disconnect()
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
                try {
                    val connection = connectionRepository.observe().first() ?: return@launch
                    if (isDue(connection)) downloadNew(connection.missing)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The settings cannot be read or saved, so neither can a problem.
                    logFailure(e)
                }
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

    private suspend fun downloadNew(missing: Set<String>) {
        // Before the first request, so that it counts even if the app is killed on the way.
        val now = clock.now()
        connectionRepository.update {
            it?.copy(connectedAt = it.connectedOrCheckedAt ?: now, checkedAt = now)
        }
        val connectedAt = connectionRepository.observe().first()?.connectedAt
        val error = downloadAndStore(missing, connectedAt)
        connectionRepository.update { connection ->
            connection?.copy(
                // The next opening of the app may try again at once when the shop was not asked.
                checkedAt = connection.checkedAt.takeIf { error != BiedronkaError.NoConnection },
                problem = error?.toShopProblem(),
            )
        }
    }

    private suspend fun downloadAndStore(
        missing: Set<String>,
        connectedAt: Instant?,
    ): BiedronkaError? =
        try {
            val newest =
                downloader.downloadNew(
                    stored = loadReceipts().keys,
                    missing = missing,
                    onReceipt = { id, content ->
                        val _ =
                            commandHandler(
                                RECEIPTS_STREAM,
                                StoreReceipt(ReceiptId(Shop.Biedronka, id), content, connectedAt),
                            )
                    },
                    onMissing = { id, error ->
                        logger.w { "Biedronka did not send a receipt: $error" }
                        updateMissing { it + id }
                    },
                )
            val stored = loadReceipts()
            updateMissing { it - stored.keys }
            when (newest) {
                is Result.Error -> newest.error
                // At each check, so that it is said until the newest receipt is there and readable.
                is Result.Success ->
                    BiedronkaError.UnknownAnswer.takeIf {
                        newest.data != null && stored[newest.data]?.read()?.receipt == null
                    }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The rest of the app has to keep working.
            logFailure(e)
            BiedronkaError.UnknownAnswer
        }

    /** By their ids. */
    private suspend fun loadReceipts(): Map<String, ReceiptDownloadedEvent> =
        eventStore
            .load<ReceiptDownloadedEvent>(RECEIPTS_STREAM)
            .filter { it.receiptId.shop == Shop.Biedronka }
            .associateBy { it.receiptId.number }

    private suspend fun updateMissing(change: (Set<String>) -> Set<String>) =
        connectionRepository.update {
            it?.copy(missing = change(it.missing))
        }

    /** Only the type, because the message could hold a receipt. */
    private fun logFailure(e: Exception) = logger.e {
        "Could not get the receipts of Biedronka: ${e::class.simpleName}"
    }
}
