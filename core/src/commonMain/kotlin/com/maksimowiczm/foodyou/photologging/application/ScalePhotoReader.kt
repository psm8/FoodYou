package com.maksimowiczm.foodyou.photologging.application

import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.photologging.domain.ListedFood
import com.maksimowiczm.foodyou.photologging.domain.PhotoServer
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentialsRepository
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import kotlinx.coroutines.flow.first

/** Sends scale photos to the photo server the user has set up, and nowhere without one. */
class ScalePhotoReader(
    private val server: PhotoServer,
    private val credentialsRepository: PhotoServerCredentialsRepository,
    private val crypto: SoftwareCrypto,
) {
    suspend fun read(
        photo: ByteArray,
        foods: List<ListedFood>,
    ): Result<Recognition, PhotoServerError> {
        val credentials =
            credentialsRepository.observe().first() ?: return Err(PhotoServerError.NotSetUp)
        return server.recognise(credentials.decrypt(crypto), photo, foods)
    }
}
