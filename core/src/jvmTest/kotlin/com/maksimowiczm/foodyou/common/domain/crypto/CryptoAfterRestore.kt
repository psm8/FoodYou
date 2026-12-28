package com.maksimowiczm.foodyou.common.domain.crypto

import javax.crypto.AEADBadTagException

/** Fails like Android's KeyStore for everything another phone encrypted. */
object CryptoAfterRestore : SoftwareCrypto {
    val encryptedOnAnotherPhone = SoftwareEncrypted(byteArrayOf(0))

    private const val THIS_PHONE: Byte = 1

    override fun encrypt(data: ByteArray) = byteArrayOf(THIS_PHONE) + data

    override fun decrypt(data: ByteArray): ByteArray {
        if (data.first() != THIS_PHONE) throw AEADBadTagException()
        return data.copyOfRange(1, data.size)
    }
}
