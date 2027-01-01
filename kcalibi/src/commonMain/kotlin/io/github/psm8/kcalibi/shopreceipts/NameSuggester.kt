package io.github.psm8.kcalibi.shopreceipts

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import io.github.psm8.kcalibi.photologging.application.loadDecrypted
import io.github.psm8.kcalibi.photologging.domain.ListedFood
import io.github.psm8.kcalibi.photologging.domain.PhotoServer
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentialsRepository
import io.github.psm8.kcalibi.photologging.domain.PhotoServerError
import io.github.psm8.kcalibi.receiptmatching.NameSuggestion
import io.github.psm8.kcalibi.receiptmatching.SentLine
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** What the photo server can suggest, from [foodsToSuggest]. The app keeps it in its databases. */
fun interface FoodsToSuggest {
    suspend fun load(): List<ListedFood>
}

/** Asks the photo server what receipt lines are. */
internal class NameSuggester(
    private val server: PhotoServer,
    private val credentialsRepository: PhotoServerCredentialsRepository,
    private val crypto: SoftwareCrypto,
    private val foods: FoodsToSuggest,
    private val clock: Clock,
    private val logger: Logger,
) {
    private var pausedUntil = Instant.DISTANT_PAST

    /** Null when no server is set up or it gave no answer. */
    suspend fun suggest(lines: List<SentLine>): List<NameSuggestion>? {
        if (clock.now() < pausedUntil) return null
        val credentials = credentialsRepository.loadDecrypted(crypto, logger) ?: return null
        return when (val result = server.suggest(credentials, lines, foods.load())) {
            is Result.Success -> result.data
            is Result.Error -> {
                logger.w { "The photo server suggested nothing: ${result.error}" }
                pauseAfter(result.error)
                null
            }
        }
    }

    /** Requests that fail count for the daily limit too, and each match the user makes asks. */
    private fun pauseAfter(error: PhotoServerError) {
        when (error) {
            PhotoServerError.ServerFailed,
            PhotoServerError.Refused,
            PhotoServerError.DailyLimitReached -> pausedUntil = clock.now() + PAUSE
            // The server did no work, and the user can have helped by the next time.
            PhotoServerError.NoConnection,
            PhotoServerError.WrongKey,
            PhotoServerError.NotSetUp -> Unit
        }
    }

    private companion object {
        val PAUSE = 15.minutes
    }
}
