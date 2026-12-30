package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.domain.crypto.decryptString
import com.maksimowiczm.foodyou.common.domain.crypto.encryptString
import kotlin.time.Instant

/**
 * The user's login to their account at Biedronka.
 *
 * @property connectedAt since when the shop is connected. Food bought before is not added by
 *   itself. Null until the shop is first asked for receipts. Logging in again does not change it.
 * @property checkedAt when the shop was last asked for new receipts. Null when it has not been
 *   asked, or could not be reached.
 * @property problem why receipts were missing then.
 * @property missing the ids of receipts that the shop listed but did not send.
 */
data class BiedronkaConnection(
    val tokens: EncryptedTokens,
    val connectedAt: Instant? = null,
    val checkedAt: Instant? = null,
    val problem: ShopProblem? = null,
    val missing: Set<String> = emptySet(),
) {
    /**
     * A login saved before there was [connectedAt] was connected at the latest when it was used.
     */
    internal val connectedOrCheckedAt: Instant?
        get() = connectedAt ?: checkedAt

    data class EncryptedTokens(val access: SoftwareEncrypted, val refresh: SoftwareEncrypted) {
        internal fun decrypt(crypto: SoftwareCrypto) =
            BiedronkaTokens(access.decryptString(crypto), refresh.decryptString(crypto))
    }
}

/** Not a data class, because its text would show the tokens in logs. */
internal class BiedronkaTokens(val access: String, val refresh: String) {
    fun encrypt(crypto: SoftwareCrypto) =
        BiedronkaConnection.EncryptedTokens(
            access = SoftwareEncrypted.encryptString(access, crypto),
            refresh = SoftwareEncrypted.encryptString(refresh, crypto),
        )
}
