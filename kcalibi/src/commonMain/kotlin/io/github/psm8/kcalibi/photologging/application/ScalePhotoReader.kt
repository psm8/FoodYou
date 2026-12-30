package io.github.psm8.kcalibi.photologging.application

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.onSuccess
import io.github.psm8.kcalibi.photologging.domain.ListedFood
import io.github.psm8.kcalibi.photologging.domain.PhotoServer
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentialsRepository
import io.github.psm8.kcalibi.photologging.domain.PhotoServerError
import io.github.psm8.kcalibi.photologging.domain.Recognition

/** Sends scale photos to the photo server the user has set up, and nowhere without one. */
class ScalePhotoReader(
    private val server: PhotoServer,
    private val credentialsRepository: PhotoServerCredentialsRepository,
    private val crypto: SoftwareCrypto,
    private val logger: Logger,
    private val photoUpdates: PhotoUpdateService,
) {
    suspend fun read(
        photo: ByteArray,
        foods: List<ListedFood>,
    ): Result<Recognition, PhotoServerError> {
        val credentials =
            credentialsRepository.loadDecrypted(crypto, logger)
                ?: return Err(PhotoServerError.NotSetUp)
        // The server can be reached, so it can also be told what it missed.
        return server.recognise(credentials, photo, foods).onSuccess { photoUpdates.sendWaiting() }
    }
}
