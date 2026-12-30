package io.github.psm8.kcalibi.shopreceipts

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.map
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Keeps the login to Biedronka valid. Only one instance may exist, because it holds the lock. */
internal class BiedronkaConnectionService(
    private val api: BiedronkaApi,
    private val repository: BiedronkaConnectionRepository,
    private val crypto: SoftwareCrypto,
    private val logger: Logger,
) {
    /** Held while tokens change: a second refresh would send a token that is no longer valid. */
    private val changingTokens = Mutex()

    /** @param redirect where the shop's page sent the user after [login]. */
    suspend fun connect(login: BiedronkaLogin, redirect: String): Result<Unit, BiedronkaError> {
        val code = loginCodeOrNull(redirect) ?: return Err(BiedronkaError.LoginRejected)
        return changeTokens {
            val old = repository.observe().first()
            when (val answer = api.exchange(code, login)) {
                is Result.Error -> answer
                is Result.Success ->
                    save { current ->
                        // Null when the user disconnected in the meantime.
                        if (old != null && current == null) null
                        else
                            BiedronkaConnection(
                                answer.data.encrypt(crypto),
                                connectedAt = current?.connectedOrCheckedAt,
                                missing = current?.missing.orEmpty(),
                            )
                    }
            }
        }
    }

    /** Does not wait for a login or refresh that is running. Its new tokens are not saved. */
    suspend fun disconnect(): Result<Unit, BiedronkaError> =
        withContext(NonCancellable) { save { null } }

    /** Refreshes the login once when the shop does not accept it. */
    suspend fun get(path: String): Result<String, BiedronkaError> {
        val connection = repository.observe().first()
        val tokens = connection?.decryptOrNull() ?: return Err(BiedronkaError.NotConnected)
        val answer = api.get(path, tokens.access)
        if (answer != Err(BiedronkaError.LoginRejected)) return answer

        return when (val refreshed = refresh(rejected = tokens)) {
            is Result.Error -> refreshed
            is Result.Success -> api.get(path, refreshed.data.access)
        }
    }

    /** @param rejected not refreshed again when another request has already replaced them. */
    private suspend fun refresh(
        rejected: BiedronkaTokens
    ): Result<BiedronkaTokens, BiedronkaError> = changeTokens {
        val old = repository.observe().first()
        val tokens = old?.decryptOrNull() ?: return@changeTokens Err(BiedronkaError.NotConnected)
        if (rejected.access != tokens.access) return@changeTokens Ok(tokens)

        val new =
            when (val answer = api.refresh(tokens.refresh)) {
                is Result.Error -> return@changeTokens answer
                is Result.Success -> answer.data
            }
        save { current ->
            // Null after the user disconnected in the meantime.
            current?.copy(tokens = new.encrypt(crypto))
        }
            .map { new }
    }

    private suspend fun save(
        transform: (BiedronkaConnection?) -> BiedronkaConnection?
    ): Result<Unit, BiedronkaError> =
        try {
            Ok(repository.update(transform))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Only its type is logged, because the message could hold a token.
            logger.e { "Could not change the saved login of Biedronka: ${e::class.simpleName}" }
            Err(BiedronkaError.LoginNotSaved)
        }

    /** Not cancelled halfway: the only valid token would be lost with the answer. */
    private suspend fun <T> changeTokens(block: suspend () -> T): T =
        withContext(NonCancellable) { changingTokens.withLock { block() } }

    private fun BiedronkaConnection.decryptOrNull(): BiedronkaTokens? =
        try {
            tokens.decrypt(crypto)
        } catch (e: Exception) {
            // A backup restores them on another phone, but not the key they are encrypted with.
            logger.e(e) { "Could not decrypt the login of Biedronka" }
            null
        }
}
