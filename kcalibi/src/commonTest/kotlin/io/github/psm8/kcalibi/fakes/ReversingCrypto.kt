package io.github.psm8.kcalibi.fakes

import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto

internal object ReversingCrypto : SoftwareCrypto {
    override fun encrypt(data: ByteArray) = data.reversedArray()

    override fun decrypt(data: ByteArray): ByteArray {
        require(data.isNotEmpty()) { "Encrypted with another key" }
        return data.reversedArray()
    }
}
