package io.github.psm8.kcalibi.features.shopreceipts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.common.di.applicationCoroutineScope
import io.github.psm8.kcalibi.features.photologging.InMemoryPreferences
import io.github.psm8.kcalibi.features.stash.FakeEventStore
import io.github.psm8.kcalibi.kcalibiModule
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnectionRepository
import io.github.psm8.kcalibi.shopreceipts.BiedronkaError
import io.github.psm8.kcalibi.shopreceipts.BiedronkaReceiptService
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import io.github.psm8.kcalibi.shopreceipts.ReceiptDownloadedEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptFoodService
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.ReceiptsOfferedEvent
import io.github.psm8.kcalibi.shopreceipts.Shop
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestPipeline
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
    private val eventStore = FakeEventStore()
    private val koin =
        koinApplication(createEagerInstances = false) {
                modules(
                    kcalibiModule,
                    receiptFoodFakes(eventStore),
                    module {
                        single(named("BiedronkaHttpClient")) { client }
                        single<DataStore<Preferences>> { preferences }
                        single<Clock> { Clock.System }
                        applicationCoroutineScope { CoroutineScope(Dispatchers.Default + Job()) }
                    },
                )
            }
            .koin
    private lateinit var service: BiedronkaReceiptService

    /** The screen opens when a test first uses it. */
    private val viewModel by lazy {
        ShopReceiptsViewModel(service, koin.get<BiedronkaConnectionRepository>(), koin.get())
    }

    @BeforeTest
    fun setUp() {
        // The one of the photo server and the one above. With a third one, which would be the real
        // one under another name, the tests would ask the shop.
        assertEquals(2, koin.getAll<HttpClient>().size)
        Dispatchers.setMain(UnconfinedTestDispatcher())
        service = koin.get()
    }

    @AfterTest
    fun tearDown() {
        // Ends before the main dispatcher is gone, which the reading of the receipts returns to.
        runBlocking { viewModel.viewModelScope.coroutineContext.job.cancelAndJoin() }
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

    @Test
    fun openingTheScreen_looksUpTheLines() = runTest {
        storeYoghurt("1")

        val _ = line("1") { it is LineOutcome.Added }
    }

    @Test
    fun notMineAndMine_changeTheLine() = runTest {
        storeYoghurt("1")
        val line = line("1") { it is LineOutcome.Added }

        viewModel.markNotMine(line.id)
        val _ = line("1") { it is LineOutcome.NotMine }

        viewModel.takeBack(line.id)
        val _ = line("1") { it is LineOutcome.Added }
    }

    @Test
    fun checkForReceipts_alsoLooksUpTheLines() = runTest {
        // The lookup from opening the screen has read all receipts before it adds the first.
        storeYoghurt("1")
        val _ = line("1") { it is LineOutcome.Added }
        storeYoghurt("2")

        viewModel.checkForReceipts()

        val _ = line("2") { it is LineOutcome.Added }
    }

    @Test
    fun addTicked_addsTheTickedReceiptsAndNeverTheOthers() = runTest {
        val connectedAt = Instant.parse("2026-01-11T00:00:00Z")
        for (number in listOf("1", "2", "3")) storeYoghurt(number, connectedAt)
        val ids = listOf("1", "2").map { ReceiptId(Shop.Biedronka, it) }
        val offer = ReceiptsOfferedEvent(ids, isCountedAsToday = false)
        eventStore.publishAll(mapOf("ShopReceipts" to listOf(offer)))
        val _ = state { it.receipts.offered.size == 2 }

        viewModel.tickOffered(ids[0], false)
        viewModel.tickOffered(ids[1], false)
        viewModel.tickOffered(ids[0], true)
        viewModel.addTicked()
        val _ = state { it.receipts.offered.isEmpty() }
        koin.get<ReceiptFoodService>().addFood()

        val _ = line("1") { it is LineOutcome.Added }
        val _ = line("2") { it is LineOutcome.BoughtBeforeConnecting }
    }

    @Test
    fun setAskBeforeAdding_turnsTheSwitchOn() = runTest {
        viewModel.setAskBeforeAdding(true)
        val asking =
            withContext(Dispatchers.Default) {
                withTimeoutOrNull(5.seconds) { state { it.asksBeforeAdding } }
            }
        assertNotNull(asking, "The setting stays off")
    }

    @Test
    fun confirm_addsTheTickedLinesAndMarksTheOthersAsNotMine() = runTest {
        storeYoghurt("1", needsConfirmation = true)
        storeYoghurt("2", needsConfirmation = true)
        viewModel.checkForReceipts()
        val _ = line("1") { it is LineOutcome.Unconfirmed }
        val unticked = line("2") { it is LineOutcome.Unconfirmed }

        viewModel.tickLine(unticked.id, false)
        for (receipt in viewModel.uiState.value!!.receipts.readable) viewModel.confirm(receipt)

        val _ = line("1") { it is LineOutcome.Added }
        val _ = line("2") { it is LineOutcome.NotMine }
    }

    private suspend fun storeYoghurt(
        receiptNumber: String,
        connectedAt: Instant = Instant.parse("2026-01-01T00:00:00Z"),
        needsConfirmation: Boolean = false,
    ) {
        val receipt =
            ReceiptDownloadedEvent(
                ReceiptId(Shop.Biedronka, receiptNumber),
                """{"date": "2026-01-10T17:00:00", "total_price": 5.0, "items":
                    [{"name": "Yoghurt", "ean": "${ownYoghurt.barcode?.value}", "quantity": 1,
                    "total_price_without_discount": 5.0}]}""",
                connectedAt,
                needsConfirmation,
            )
        eventStore.publishAll(mapOf("ShopReceipts" to listOf(receipt)))
    }

    /** The line of the receipt, when it has become this. In real time, like the work before. */
    private suspend fun line(
        receiptNumber: String,
        condition: (LineOutcome) -> Boolean,
    ): LineUiState {
        fun ShopReceiptsUiState.line() =
            receipts.readable.find { it.id.number == receiptNumber }?.lines?.single()
        val state =
            withContext(Dispatchers.Default) {
                withTimeoutOrNull(5.seconds) {
                    state { state -> state.line()?.let { condition(it.outcome) } == true }
                }
            }
        return assertNotNull(state?.line(), "It stays ${viewModel.uiState.value?.line()?.outcome}")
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
