package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.domain.crypto.decryptString
import com.maksimowiczm.foodyou.common.domain.crypto.encryptString
import kotlin.time.Instant

/**
 * The user's login to their account at Biedronka.
 *
 * @property connectedAt when the user logged in.
 * @property refreshedAt when the login was last refreshed without the user.
 */
data class BiedronkaConnection(
    val accessToken: SoftwareEncrypted,
    val refreshToken: SoftwareEncrypted,
    val connectedAt: Instant,
    val refreshedAt: Instant?,
) {
    internal fun decrypt(crypto: SoftwareCrypto) =
        BiedronkaTokens(accessToken.decryptString(crypto), refreshToken.decryptString(crypto))
}

/** Not a data class, because its text would show the tokens in logs. */
internal class BiedronkaTokens(val access: String, val refresh: String) {
    fun encrypt(crypto: SoftwareCrypto, connectedAt: Instant, refreshedAt: Instant?) =
        BiedronkaConnection(
            accessToken = SoftwareEncrypted.encryptString(access, crypto),
            refreshToken = SoftwareEncrypted.encryptString(refresh, crypto),
            connectedAt = connectedAt,
            refreshedAt = refreshedAt,
        )
}
