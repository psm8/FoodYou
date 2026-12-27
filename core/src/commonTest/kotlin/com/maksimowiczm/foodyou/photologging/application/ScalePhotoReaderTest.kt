package com.maksimowiczm.foodyou.photologging.application

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.photologging.FakePhotoServer
import com.maksimowiczm.foodyou.photologging.FixedCredentials
import com.maksimowiczm.foodyou.photologging.InMemoryPreferences
import com.maksimowiczm.foodyou.photologging.ReversingCrypto
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentials
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdate
import com.maksimowiczm.foodyou.photologging.infrastructure.PhotoUpdateRepositoryImpl
import com.maksimowiczm.foodyou.photologging.testCredentials
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class ScalePhotoReaderTest {
    private val photo = byteArrayOf(1, 2, 3)
    private val server = FakePhotoServer()
    private val waiting = PhotoUpdateRepositoryImpl(InMemoryPreferences())

    @Test
    fun read_noServerSetUp_sendsNothing() = runTest {
        val result = reader(credentials = null).read(photo, emptyList())

        assertEquals(Err(PhotoServerError.NotSetUp), result)
        assertEquals(emptyList(), server.photosSentTo)
    }

    @Test
    fun read_serverSetUp_sendsThePhotoThereWithTheDecryptedKey() = runTest {
        val result = reader(testCredentials).read(photo, emptyList())

        assertEquals(Ok(server.recognition), result)
        assertEquals(listOf("https://food.example" to "secret"), server.photosSentTo)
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
        assertEquals(emptyList(), server.photosSentTo)
    }

    @Test
    fun read_serverReachedAgain_isAlsoSentTheWaitingUpdate() = runTest {
        waiting.update { listOf(PhotoUpdate.DeleteAll) }

        val _ = reader(testCredentials).read(photo, emptyList())
        testScheduler.runCurrent()

        assertEquals(listOf<PhotoUpdate>(PhotoUpdate.DeleteAll), server.updates)
    }

    private fun TestScope.reader(credentials: PhotoServerCredentials?): ScalePhotoReader {
        val repository = FixedCredentials(credentials)
        return ScalePhotoReader(
            server = server,
            credentialsRepository = repository,
            crypto = ReversingCrypto,
            logger = Logger,
            photoUpdates =
                PhotoUpdateService(
                    server,
                    repository,
                    waiting,
                    ReversingCrypto,
                    Logger,
                    backgroundScope,
                ),
        )
    }
}
