package io.github.psm8.kcalibi.photologging.application

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import io.github.psm8.kcalibi.photologging.domain.PhotoServer
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentialsRepository
import io.github.psm8.kcalibi.photologging.domain.PhotoServerError
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdate
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdateRepository
import io.github.psm8.kcalibi.photologging.domain.adding
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val RETRY_DELAY = 1.minutes

/** Delivers photo updates to the photo server, and keeps each one until that worked. */
class PhotoUpdateService(
    private val server: PhotoServer,
    private val credentialsRepository: PhotoServerCredentialsRepository,
    private val repository: PhotoUpdateRepository,
    private val crypto: SoftwareCrypto,
    private val logger: Logger,
    private val scope: CoroutineScope,
) {
    // One at a time, so that a deletion is never overtaken by an older confirmation.
    private val sending = Mutex()

    // Keeps an update from being stored for a server that is being removed.
    private val storing = Mutex()

    private var retry: Job? = null

    fun observeWaiting(): Flow<List<PhotoUpdate>> = repository.observe()

    /** Returns once the [updates] are stored. Drops them when no photo server is set up. */
    suspend fun add(updates: List<PhotoUpdate>) {
        storing.withLock {
            if (credentialsRepository.observe().first() == null) return
            repository.update { updates.fold(it, List<PhotoUpdate>::adding) }
        }
        sendWaiting()
    }

    /** Removes the photo server and what waits for it, which must not reach another server. */
    suspend fun removeServer() {
        storing.withLock {
            // First, so that nothing is left for another server if the app is killed in between.
            repository.update { emptyList() }
            credentialsRepository.save(null)
        }
    }

    /** Sends what is waiting, in the background, and again later if the server cannot take it. */
    fun sendWaiting() {
        scope.launch {
            sending.withLock {
                retry?.cancel()
                val isRetryUseful = sendAll()
                retry =
                    if (isRetryUseful)
                        scope.launch {
                            delay(RETRY_DELAY)
                            sendWaiting()
                        }
                    else null
            }
        }
    }

    /** Returns whether something is left that the server can take without the user's help. */
    private suspend fun sendAll(): Boolean {
        val failed = mutableSetOf<PhotoUpdate>()
        while (true) {
            // Both loaded again each time: the server can be another one by now, and a deletion can
            // have dropped the next update.
            val credentials = credentialsRepository.loadDecrypted(crypto, logger) ?: return false
            val update =
                repository.observe().first().firstOrNull { next ->
                    next !in failed && failed.none { it.holdsUp(next) }
                } ?: return failed.isNotEmpty()
            when (val result = server.send(credentials, update)) {
                is Result.Success -> remove(update)
                is Result.Error -> {
                    logger.w { "The photo server did not take $update: ${result.error}" }
                    when (result.error) {
                        PhotoServerError.Refused -> remove(update)
                        // Can concern this update alone, which must not hold back a deletion.
                        PhotoServerError.ServerFailed -> {
                            failed += update
                            if (update is PhotoUpdate.RememberLineMatch) moveToEnd(update)
                        }
                        PhotoServerError.NoConnection -> return true
                        PhotoServerError.NotSetUp,
                        PhotoServerError.WrongKey,
                        PhotoServerError.DailyLimitReached -> return false
                    }
                }
            }
        }
    }

    /**
     * What arrives before a deletion is deleted with the rest. And a server that fails at one
     * match, such as one that cannot store any yet, would most likely fail at all of them.
     */
    private fun PhotoUpdate.holdsUp(next: PhotoUpdate): Boolean =
        deletesAllOf(next) ||
            this is PhotoUpdate.RememberLineMatch && next is PhotoUpdate.RememberLineMatch

    /**
     * So that a match that always fails is not the first of every run. Not when a deletion has
     * dropped it in the meantime.
     */
    private suspend fun moveToEnd(match: PhotoUpdate.RememberLineMatch) = repository.update {
        if (match in it) it - match + match else it
    }

    private suspend fun remove(update: PhotoUpdate) = repository.update { it - update }
}
