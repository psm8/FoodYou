package com.maksimowiczm.foodyou.photologging.application

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.domain.crypto.encryptString
import com.maksimowiczm.foodyou.photologging.domain.ListedFood
import com.maksimowiczm.foodyou.photologging.domain.PhotoServer
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentials
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentialsRepository
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.RecognisedFood
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

class ScalePhotoReaderTest {
    private val photo = byteArrayOf(1, 2, 3)
    private val recognition = Recognition(RecognisedFood.UnknownMeal, null, isWithoutScale = false)

    /** The address and key of each photo sent. */
    private val sent = mutableListOf<Pair<String, String>>()

    @Test
    fun read_noServerSetUp_sendsNothing() = runTest {
        val result = reader(credentials = null).read(photo, emptyList())

        assertEquals(Err(PhotoServerError.NotSetUp), result)
        assertEquals(emptyList(), sent)
    }

    @Test
    fun read_serverSetUp_sendsThePhotoThereWithTheDecryptedKey() = runTest {
        val credentials =
            PhotoServerCredentials(
                address = SoftwareEncrypted.encryptString("https://food.example", ReversingCrypto),
                key = SoftwareEncrypted.encryptString("secret", ReversingCrypto),
            )

        val result = reader(credentials).read(photo, emptyList())

        assertEquals(Ok(recognition), result)
        assertEquals(listOf("https://food.example" to "secret"), sent)
    }

    @Test
    fun read_credentialsFromAnotherPhone_asksToSetUpAndSendsNothing() = runTest {
        val unreadable =
            PhotoServerCredentials(
                address = SoftwareEncrypted(byteArrayOf()),
                key = SoftwareEncrypted(byteArrayOf()),
            )

        val result = reader(unreadable).read(photo, emptyList())

        assertEquals(Err(PhotoServerError.NotSetUp), result)
        assertEquals(emptyList(), sent)
    }

    private fun reader(credentials: PhotoServerCredentials?) =
        ScalePhotoReader(
            server =
                object : PhotoServer {
                    override suspend fun checkKey(credentials: PhotoServerCredentials.Decrypted) =
                        error("Not used")

                    override suspend fun recognise(
                        credentials: PhotoServerCredentials.Decrypted,
                        photo: ByteArray,
                        foods: List<ListedFood>,
                    ): Result<Recognition, PhotoServerError> {
                        sent += credentials.address to credentials.key
                        return Ok(recognition)
                    }
                },
            credentialsRepository =
                object : PhotoServerCredentialsRepository {
                    override fun observe() = flowOf(credentials)

                    override suspend fun save(credentials: PhotoServerCredentials?) =
                        error("Not used")
                },
            crypto = ReversingCrypto,
            logger = Logger,
        )

    private object ReversingCrypto : SoftwareCrypto {
        override fun encrypt(data: ByteArray) = data.reversedArray()

        override fun decrypt(data: ByteArray): ByteArray {
            require(data.isNotEmpty()) { "Encrypted with another key" }
            return data.reversedArray()
        }
    }
}
