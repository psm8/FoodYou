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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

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
    private val settingsRepository: ReceiptSettingsRepository,
    private val downloader: BiedronkaReceiptDownloader,
    private val eventStore: EventStore,
    eventNotifier: EventNotifier,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val logger: Logger,
) {
    private val commandHandler =
        receiptDecider.asHandler(eventStore, eventStore + eventNotifier.asEventSink())

    // An answer to an offer can come twice or during a download.
    private val changing = Mutex()

    private val running = MutableStateFlow<Job?>(null)

    val isDownloading: Flow<Boolean> = running.map { it != null }

    /** Read again each time, so an update of the app can read more of them. */
    fun observeReceipts(): Flow<List<StoredReceipt>> =
        eventStore.observe<ReceiptEvent>(RECEIPTS_STREAM).map { it.toStoredReceipts() }

    fun observeAskBeforeAdding(): Flow<Boolean> = settingsRepository.observeAskBeforeAdding()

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

    /**
     * Adds the food of the [chosen] receipts that are offered, and never that of the [notChosen].
     * In the scope of the app, because it must not end when the user leaves the screen.
     */
    fun chooseOffered(chosen: Set<ReceiptId>, notChosen: Set<ReceiptId>) {
        val _ = scope.launch {
            // After a failure they stay offered.
            logFailure { handle(ReceiptCommand.Choose(chosen, notChosen, clock.now())) }
        }
    }

    /** Only for new receipts that arrive later, so turning it off adds none that came before. */
    fun setAskBeforeAdding(isOn: Boolean) {
        val _ = scope.launch { logFailure { settingsRepository.setAskBeforeAdding(isOn) } }
    }

    private fun start(isDue: (BiedronkaConnection) -> Boolean) {
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                // Fails when the settings cannot be read or saved, so neither can a problem.
                logFailure {
                    val connection = connectionRepository.observe().first()
                    if (connection != null && isDue(connection)) downloadNew(connection.missing)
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
            it?.copy(connectedAt = it.connectedAt ?: now, checkedAt = now)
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
                        handle(
                            ReceiptCommand.Store(
                                ReceiptId(Shop.Biedronka, id),
                                content,
                                connectedAt,
                                needsConfirmation = observeAskBeforeAdding().first(),
                            )
                        )
                    },
                    onMissing = { id, error ->
                        logger.w { "Biedronka did not send a receipt: $error" }
                        updateMissing { it + id }
                    },
                )
            val stored = loadReceipts()
            updateMissing { it - stored.keys }
            if (newest is Result.Success && hasArrivedOrIsMissing(newest.data, stored.keys))
                offerReceipts(stored.values.toList())
            when (newest) {
                is Result.Error -> newest.error
                // At each check, so that it is said until the newest receipt is there and readable.
                is Result.Success ->
                    BiedronkaError.UnknownAnswer.takeIf {
                        newest.data != null && stored[newest.data]?.receipt == null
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
    private suspend fun loadReceipts(): Map<String, StoredReceipt> =
        eventStore
            .load<ReceiptEvent>(RECEIPTS_STREAM)
            .toStoredReceipts()
            .filter { it.id.shop == Shop.Biedronka }
            .associateBy { it.id.number }

    /**
     * Receipts arrive oldest first, so without the [newest] listed one the shop was not asked for
     * all of them. A missing one may never come, so it does not hold up the offer.
     */
    private suspend fun hasArrivedOrIsMissing(newest: String?, stored: Set<String>): Boolean =
        newest in stored || newest in connectionRepository.observe().first()?.missing.orEmpty()

    /**
     * After each check, because a receipt that was missing or unreadable can arrive later. Those
     * offered before are left out.
     */
    private suspend fun offerReceipts(stored: List<StoredReceipt>) {
        val today = clock.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        handle(stored.toOffer(today))
    }

    private suspend fun handle(command: ReceiptCommand) = changing.withLock {
        val _ = commandHandler(RECEIPTS_STREAM, command)
    }

    private suspend fun updateMissing(change: (Set<String>) -> Set<String>) =
        connectionRepository.update {
            it?.copy(missing = change(it.missing))
        }

    private suspend fun logFailure(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFailure(e)
        }
    }

    /** Only the type, because the message could hold a receipt. */
    private fun logFailure(e: Exception) = logger.e {
        "Could not get or change the receipts of Biedronka: ${e::class.simpleName}"
    }
}
