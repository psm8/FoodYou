package io.github.psm8.kcalibi.shopreceipts

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.map
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Keeps the login to Biedronka valid. Only one instance may exist, because it holds the lock. */
class BiedronkaConnectionService
internal constructor(
    private val api: BiedronkaApi,
    private val repository: BiedronkaConnectionRepository,
    private val crypto: SoftwareCrypto,
    private val clock: Clock,
    private val logger: Logger,
) {
    /** Held while tokens change: a second refresh would send a token that is no longer valid. */
    private val changingTokens = Mutex()

    fun observe(): Flow<BiedronkaConnection?> = repository.observe()

    /** @param redirect where the shop's page sent the user after [login]. */
    suspend fun connect(login: BiedronkaLogin, redirect: String): Result<Unit, BiedronkaError> {
        val code = loginCodeOrNull(redirect) ?: return Err(BiedronkaError.LoginRejected)
        return changeTokens {
            api.exchange(code, login).saved(clock.now(), refreshedAt = null).map {}
        }
    }

    suspend fun refresh(): Result<Unit, BiedronkaError> = refreshUnlessNewerThan(null).map {}

    /** Refreshes the login once when the shop does not accept it. */
    internal suspend fun get(path: String): Result<String, BiedronkaError> {
        val tokens =
            repository.observe().first()?.decryptOrNull() ?: return Err(BiedronkaError.NotConnected)
        val answer = api.get(path, tokens.access)
        if (answer != Err(BiedronkaError.LoginRejected)) return answer

        return when (val refreshed = refreshUnlessNewerThan(tokens)) {
            is Result.Error -> refreshed
            is Result.Success -> api.get(path, refreshed.data.access)
        }
    }

    /** @param rejected not refreshed again when another request has already replaced them. */
    private suspend fun refreshUnlessNewerThan(
        rejected: BiedronkaTokens?
    ): Result<BiedronkaTokens, BiedronkaError> = changeTokens {
        val connection = repository.observe().first()
        val tokens =
            connection?.decryptOrNull() ?: return@changeTokens Err(BiedronkaError.NotConnected)
        if (rejected != null && rejected.access != tokens.access) return@changeTokens Ok(tokens)

        api.refresh(tokens.refresh).saved(connection.connectedAt, refreshedAt = clock.now())
    }

    private suspend fun Result<BiedronkaTokens, BiedronkaError>.saved(
        connectedAt: Instant,
        refreshedAt: Instant?,
    ): Result<BiedronkaTokens, BiedronkaError> {
        val tokens =
            when (this) {
                is Result.Error -> return this
                is Result.Success -> data
            }
        return try {
            repository.save(tokens.encrypt(crypto, connectedAt, refreshedAt))
            Ok(tokens)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Only its type is logged, because the message could hold a token.
            logger.e { "Could not save the login of Biedronka: ${e::class.simpleName}" }
            Err(BiedronkaError.LoginNotSaved)
        }
    }

    /** Not cancelled halfway: the only valid token would be lost with the answer. */
    private suspend fun <T> changeTokens(block: suspend () -> T): T =
        withContext(NonCancellable) { changingTokens.withLock { block() } }

    private fun BiedronkaConnection.decryptOrNull(): BiedronkaTokens? =
        try {
            decrypt(crypto)
        } catch (e: Exception) {
            // A backup restores them on another phone, but not the key they are encrypted with.
            logger.e(e) { "Could not decrypt the login of Biedronka" }
            null
        }
}
