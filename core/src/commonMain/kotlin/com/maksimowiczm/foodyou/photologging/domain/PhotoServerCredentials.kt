package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.domain.crypto.decryptString
import io.ktor.http.URLProtocol
import io.ktor.http.parseUrl

data class PhotoServerCredentials(val address: SoftwareEncrypted, val key: SoftwareEncrypted) {
    fun decrypt(crypto: SoftwareCrypto) =
        Decrypted(address = address.decryptString(crypto), key = key.decryptString(crypto))

    /** Not a data class, because its text would show the key in logs. */
    class Decrypted(val address: String, val key: String)
}

/** The address without a slash at the end, or null when the key would not be safe there. */
fun photoServerAddressOrNull(text: String): String? {
    val address = text.trim().trimEnd('/')
    val url = parseUrl(address) ?: return null
    return address.takeIf { url.protocol == URLProtocol.HTTPS && url.host.isNotEmpty() }
}
