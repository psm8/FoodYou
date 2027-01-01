package com.maksimowiczm.foodyou.features.privacy

import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.app.TestFoodDataCentralSettingsRepository
import com.maksimowiczm.foodyou.app.TestOpenFoodFactsSettingsRepository
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralSettings
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSettings
import io.github.psm8.kcalibi.features.photologging.FakeCredentialsRepository
import io.github.psm8.kcalibi.features.photologging.FakePhotoServer
import io.github.psm8.kcalibi.features.photologging.FakePhotoUpdateRepository
import io.github.psm8.kcalibi.features.photologging.ReversingCrypto
import io.github.psm8.kcalibi.features.photologging.credentials
import io.github.psm8.kcalibi.photologging.application.PhotoUpdateService
import io.github.psm8.kcalibi.photologging.domain.PhotoServerError
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class PrivacyViewModelTest {
    private val server = FakePhotoServer(Err(PhotoServerError.NoConnection))
    private val updates = FakePhotoUpdateRepository()

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun deleteReceipts_isOnlySaidToBeDoneWhenTheServerDidIt() = runTest {
        val viewModel = viewModel()
        server.acceptsUpdates = false

        viewModel.deleteReceipts()
        runCurrent()
        assertEquals(ReceiptsDeletion.Waiting, viewModel.deletion())

        // Delivered by something else, like the next start of the app.
        updates.waiting.value = emptyList()
        runCurrent()
        assertEquals(ReceiptsDeletion.Done, viewModel.deletion())
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun removedServer_didNotDeleteTheReceipts() = runTest {
        val viewModel = viewModel()
        server.acceptsUpdates = false
        viewModel.deleteReceipts()
        runCurrent()
        assertEquals(listOf<PhotoUpdate>(PhotoUpdate.DeleteLineMatches), updates.waiting.value)

        viewModel.removePhotoServer()
        runCurrent()

        assertEquals(emptyList(), updates.waiting.value)
        assertEquals(null, viewModel.deletion())
        viewModel.viewModelScope.cancel()
    }

    private fun PrivacyViewModel.deletion() = foodSearchPreferences.value.receiptsDeletion

    private fun TestScope.viewModel(): PrivacyViewModel {
        val credentials = FakeCredentialsRepository(credentials())
        val viewModel =
            PrivacyViewModel(
                TestOpenFoodFactsSettingsRepository(OpenFoodFactsSettings(remoteEnabled = false)),
                TestFoodDataCentralSettingsRepository(
                    FoodDataCentralSettings(remoteEnabled = false, apiKey = null)
                ),
                credentials,
                PhotoUpdateService(
                    server,
                    credentials,
                    updates,
                    ReversingCrypto,
                    Logger,
                    backgroundScope,
                ),
            )
        // The preferences are only kept up to date while the screen is open.
        val _ = backgroundScope.launch { viewModel.foodSearchPreferences.collect {} }
        return viewModel
    }
}
