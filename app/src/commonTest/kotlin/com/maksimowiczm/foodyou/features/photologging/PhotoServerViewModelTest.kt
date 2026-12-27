package com.maksimowiczm.foodyou.features.photologging

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.domain.crypto.decryptString
import com.maksimowiczm.foodyou.photologging.application.PhotoUpdateService
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

class PhotoServerViewModelTest {
    private val repository = FakeCredentialsRepository()
    private val server = FakePhotoServer(Err(PhotoServerError.ServerFailed))
    private val updates = FakePhotoUpdateRepository()
    private val viewModel =
        PhotoServerViewModel(
            server = server,
            credentialsRepository = repository,
            crypto = ReversingCrypto,
            photoUpdates =
                PhotoUpdateService(
                    server,
                    repository,
                    updates,
                    ReversingCrypto,
                    Logger,
                    CoroutineScope(UnconfinedTestDispatcher()),
                ),
        )

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun save_wrongKey_isReportedAndNotSaved() = runTest {
        viewModel.save("https://food.example", "wrong")

        assertEquals(PhotoServerUiState(error = PhotoServerError.WrongKey), viewModel.uiState.value)
        assertNull(repository.saved.value)
    }

    @Test
    fun save_rightKeyAfterAWrongOne_storesAddressAndKeyEncrypted() = runTest {
        viewModel.save("https://food.example", "wrong")

        viewModel.save("https://food.example", " ${FakePhotoServer.KEY} ")

        assertEquals(PhotoServerSavedUiEvent, viewModel.savedEvent.first())
        val saved = assertNotNull(repository.saved.value)
        assertEquals("https://food.example", saved.address.decryptString(ReversingCrypto))
        assertEquals(FakePhotoServer.KEY, saved.key.decryptString(ReversingCrypto))
        assertNull(viewModel.uiState.value.error)
    }

    @Test
    fun save_rightKey_sendsWhatTheWrongOneHeldBack() = runTest {
        updates.waiting.value = listOf(PhotoUpdate.DeleteAll)

        viewModel.save("https://food.example", FakePhotoServer.KEY)

        assertEquals(listOf<PhotoUpdate>(PhotoUpdate.DeleteAll), server.updates)
    }
}
