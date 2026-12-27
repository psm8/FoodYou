package com.maksimowiczm.foodyou.photologging.application

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.photologging.domain.PhotoServer
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentialsRepository
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdate
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdateRepository
import com.maksimowiczm.foodyou.photologging.domain.adding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    private val mutex = Mutex()

    fun observeWaiting(): Flow<List<PhotoUpdate>> = repository.observe()

    /** Returns once the [updates] are stored. Drops them when no photo server is set up. */
    suspend fun add(updates: List<PhotoUpdate>) {
        if (credentialsRepository.observe().first() == null) return
        repository.update { updates.fold(it, List<PhotoUpdate>::adding) }
        sendWaiting()
    }

    /** Sends what is waiting, in the background. */
    fun sendWaiting() {
        scope.launch { mutex.withLock { sendAll() } }
    }

    private suspend fun sendAll() {
        val credentials = credentialsRepository.loadDecrypted(crypto, logger) ?: return
        val failed = mutableSetOf<PhotoUpdate>()
        while (true) {
            // Loaded again each time, because a deletion can have dropped the next one.
            val update = repository.observe().first().firstOrNull { it !in failed } ?: return
            when (val result = server.send(credentials, update)) {
                is Result.Success -> remove(update)
                is Result.Error ->
                    when (result.error) {
                        PhotoServerError.Refused -> {
                            logger.w { "The photo server refused $update for good" }
                            remove(update)
                        }
                        // Can concern this update alone, which must not hold back a deletion. But
                        // nothing older than a deletion of all photos may be confirmed before it.
                        PhotoServerError.ServerFailed ->
                            if (update == PhotoUpdate.DeleteAll) return else failed += update
                        PhotoServerError.NotSetUp,
                        PhotoServerError.WrongKey,
                        PhotoServerError.DailyLimitReached,
                        PhotoServerError.NoConnection -> return
                    }
            }
        }
    }

    private suspend fun remove(update: PhotoUpdate) = repository.update { it - update }
}
