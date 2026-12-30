package io.github.psm8.kcalibi.features.shopreceipts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.di.applicationCoroutineScope
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import io.github.psm8.kcalibi.features.photologging.InMemoryPreferences
import io.github.psm8.kcalibi.features.photologging.ReversingCrypto
import io.github.psm8.kcalibi.features.stash.FakeEventStore
import io.github.psm8.kcalibi.kcalibiModule
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnectionRepository
import io.github.psm8.kcalibi.shopreceipts.BiedronkaError
import io.github.psm8.kcalibi.shopreceipts.BiedronkaReceiptService
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestPipeline
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.io.IOException
import org.koin.core.qualifier.named
import org.koin.dsl.koinApplication
import org.koin.dsl.module

class ShopReceiptsViewModelTest {
    private val requests = MutableStateFlow(0)
    private val connectionBreaks = CompletableDeferred<Unit>()

    /** Sends nothing. */
    private val client =
        HttpClient().apply {
            requestPipeline.intercept(HttpRequestPipeline.Before) {
                requests.update { it + 1 }
                connectionBreaks.await()
                throw IOException("The connection broke")
            }
        }
    private val preferences = InMemoryPreferences()
    private val koin =
        koinApplication(createEagerInstances = false) {
                modules(
                    kcalibiModule,
                    module {
                        single(named("BiedronkaHttpClient")) { client }
                        single<DataStore<Preferences>> { preferences }
                        single<EventStore> { FakeEventStore() }
                        single<EventNotifier> { InMemoryEventNotifier() }
                        single<SoftwareCrypto> { ReversingCrypto }
                        single<Clock> { Clock.System }
                        single<Logger> { Logger }
                        applicationCoroutineScope { CoroutineScope(Dispatchers.Default + Job()) }
                    },
                )
            }
            .koin
    private lateinit var service: BiedronkaReceiptService
    private lateinit var viewModel: ShopReceiptsViewModel

    @BeforeTest
    fun setUp() {
        // The one of the photo server and the one above. With a third one, which would be the real
        // one under another name, the tests would ask the shop.
        assertEquals(2, koin.getAll<HttpClient>().size)
        Dispatchers.setMain(UnconfinedTestDispatcher())
        service = koin.get()
        viewModel = ShopReceiptsViewModel(service, koin.get<BiedronkaConnectionRepository>())
    }

    @AfterTest
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        koin.close()
        Dispatchers.resetMain()
    }

    @Test
    fun finishLogin_closesThePageAtOnceAndSaysWhenItFailed() = runTest {
        viewModel.openLogin()

        viewModel.finishLogin("app://cma20.biedronka.pl?code=made.up")

        assertNull(state { it.login.isRunning }.login.page)

        connectionBreaks.complete(Unit)
        val login = state { !it.login.isRunning }.login
        assertEquals(BiedronkaError.ConnectionLost, login.error)
        assertNull(login.page)
    }

    @Test
    fun disconnect_deletesTheLogin() = runTest {
        connectedAndJustChecked()

        viewModel.disconnect()

        assertEquals(emptyPreferences(), preferences.data.value)
    }

    @Test
    fun checkForReceipts_rightAfterACheck_asksTheShop() = runTest {
        connectedAndJustChecked()
        connectionBreaks.complete(Unit)

        viewModel.checkForReceipts()

        val _ = service.isDownloading.first { !it }
        assertEquals(1, requests.value)
    }

    private suspend fun state(condition: (ShopReceiptsUiState) -> Boolean) =
        viewModel.uiState.first { it != null && condition(it) }!!

    private suspend fun connectedAndJustChecked() {
        val _ = preferences.edit {
            it[byteArrayPreferencesKey("biedronka:accessToken")] = "access".encodeToByteArray()
            it[byteArrayPreferencesKey("biedronka:refreshToken")] = "refresh".encodeToByteArray()
            it[longPreferencesKey("biedronka:checkedAt")] = Clock.System.now().toEpochMilliseconds()
        }
    }
}
