package com.maksimowiczm.foodyou.photologging.application

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentials
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentialsRepository
import kotlinx.coroutines.flow.first

/** Null when no photo server is set up or it has to be set up again. */
internal suspend fun PhotoServerCredentialsRepository.loadDecrypted(
    crypto: SoftwareCrypto,
    logger: Logger,
): PhotoServerCredentials.Decrypted? {
    val credentials = observe().first() ?: return null
    return try {
        credentials.decrypt(crypto)
    } catch (e: Exception) {
        // A backup restores them on another phone, but not the key they are encrypted with.
        logger.e(e) { "Could not decrypt the address and key of the photo server" }
        null
    }
}
