package io.github.psm8.kcalibi.features.shopreceipts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.di.applicationCoroutineScope
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.userproduct.application.UserProductService
import com.maksimowiczm.foodyou.userproduct.domain.UserProductCommand
import com.maksimowiczm.foodyou.userproduct.domain.toSnapshot
import io.github.psm8.kcalibi.capabilities.foodtoadd.FoodToAdd
import io.github.psm8.kcalibi.capabilities.foodtoadd.foodToAdd
import io.github.psm8.kcalibi.capabilities.foodtoadd.withQuantityOrNull
import io.github.psm8.kcalibi.dailygoal.DailyGoalService
import io.github.psm8.kcalibi.features.assumedeating.assumedEating
import io.github.psm8.kcalibi.features.photologging.InMemoryPreferences
import io.github.psm8.kcalibi.features.stash.FakeEventStore
import io.github.psm8.kcalibi.kcalibiModule
import io.github.psm8.kcalibi.receiptmatching.NameSuggestion
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnectionRepository
import io.github.psm8.kcalibi.shopreceipts.BiedronkaError
import io.github.psm8.kcalibi.shopreceipts.BiedronkaReceiptService
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import io.github.psm8.kcalibi.shopreceipts.ProductMatch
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
                        single { DailyGoalService(get(), get()) }
                        assumedEating()
                        applicationCoroutineScope { CoroutineScope(Dispatchers.Default + Job()) }
                    },
                )
            }
            .koin
    private lateinit var service: BiedronkaReceiptService
    private val yoghurt = ownYoghurt.toSnapshot()

    /** What every food the user picks turns out to be. */
    private var chosenFood: RemoteData<FoodToAdd> = RemoteData.NotFound

    private val loadedIds = mutableListOf<FoodSnapshotId.Tracked>()
    private val ownProducts = mutableMapOf<String, FoodSnapshotId.UserProduct>()

    /** The screen opens when a test first uses it. */
    private val viewModel by lazy {
        ShopReceiptsViewModel(
            service,
            koin.get<BiedronkaConnectionRepository>(),
            koin.get(),
            koin.get(),
            loadFood = {
                loadedIds += it
                chosenFood
            },
            findUserProduct = ownProducts::get,
        )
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
    fun matchToNotFood_changesALineThatWaits() = runTest {
        storeLine("1", name = "Soap", barcode = null)

        viewModel.matchToNotFood(line("1") { it is LineOutcome.Unmatched }.id)

        val _ = line("1") { it == LineOutcome.NotFood }
    }

    @Test
    fun chosenFood_isAddedInTheAmountOfOnePiece() = runTest {
        koin.get<UserProductService>().handle(ownYoghurt.id, UserProductCommand.Create(ownYoghurt))
        storeLine("1", name = "Rolls", barcode = null, amount = 2)
        val line = line("1") { it is LineOutcome.Unmatched }
        chosenFood = RemoteData.Success(foodToAdd(yoghurt, null, null, isLiquid = false))

        viewModel.chooseFood(line, yoghurt.id)
        val chosen = assertNotNull(viewModel.chosenFood.value)
        viewModel.matchChosenFood(
            assertNotNull(chosen.food.snapshot.withQuantityOrNull(150.grams.toAbsoluteQuantity()))
        )

        assertNull(viewModel.chosenFood.value)
        val added = line("1") { it is LineOutcome.Added }.outcome as LineOutcome.Added
        assertEquals(300.0, added.food.quantity.absoluteQuantity.forceWeight().grams)
    }

    @Test
    fun chosenFood_thatCannotBeCounted_isSaidAndMatchesNothing() = runTest {
        storeLine("1", name = "Rolls", barcode = null)
        val line = line("1") { it is LineOutcome.Unmatched }

        viewModel.chooseFood(line, yoghurt.id)
        assertEquals(MatchUiEvent.FoodUnavailable, viewModel.uiEvents.first())

        val withoutCalories = yoghurt.copy(nutritionFacts = NutritionFacts())
        chosenFood = RemoteData.Success(foodToAdd(withoutCalories, null, null, isLiquid = false))
        viewModel.chooseFood(line, yoghurt.id)
        assertEquals(MatchUiEvent.NoCalories(withoutCalories), viewModel.uiEvents.first())
        assertNull(viewModel.chosenFood.value)
    }

    @Test
    fun chosenFood_isSaidToCountLater_whenTheLineWasAddedBefore() = runTest {
        koin.get<UserProductService>().handle(ownYoghurt.id, UserProductCommand.Create(ownYoghurt))
        storeLine("1", name = "Rolls", barcode = null)
        val piece = foodToAdd(yoghurt, null, 150.grams.toAbsoluteQuantity(), isLiquid = false)
        chosenFood = RemoteData.Success(piece)
        suspend fun messageAfterMatching(line: LineUiState): MatchUiEvent? {
            viewModel.chooseFood(line, yoghurt.id)
            viewModel.matchChosenFood(piece.snapshot)
            return withTimeoutOrNull(1.seconds) { viewModel.uiEvents.first() }
        }

        assertNull(messageAfterMatching(line("1") { it is LineOutcome.Unmatched }))
        assertEquals(
            MatchUiEvent.CountsLater(yoghurt),
            messageAfterMatching(line("1") { it is LineOutcome.Added }),
        )
    }

    @Test
    fun enterPackSize_asksForTheSizeOfTheFoodThatWasFound() = runTest {
        storeLine("1", name = "Rolls", barcode = null)
        val line = line("1") { it is LineOutcome.Unmatched }

        // Remote products can have a size of zero.
        val size = 0.grams.toAbsoluteQuantity()
        viewModel.enterPackSize(line, ProductMatch.Food(yoghurt, null, size))

        val chosen = assertNotNull(viewModel.chosenFood.value)
        assertEquals(yoghurt, chosen.food.snapshot.snapshot)
        assertNull(chosen.food.snapshot.quantity.packageQuantity)
    }

    @Test
    fun enteredPackSize_keepsThatTheBarcodeChoseTheFood_unlikeAFoodTheUserChose() = runTest {
        koin.get<UserProductService>().handle(ownYoghurt.id, UserProductCommand.Create(ownYoghurt))
        storeLine("1", name = "Rolls", barcode = null)
        val line = line("1") { it is LineOutcome.Unmatched }
        val piece = foodToAdd(yoghurt, null, 150.grams.toAbsoluteQuantity(), isLiquid = false)
        chosenFood = RemoteData.Success(piece)

        viewModel.enterPackSize(line, ProductMatch.Food(yoghurt, null, null, isByBarcode = true))
        viewModel.matchChosenFood(piece.snapshot)
        assertEquals(true, line("1") { it is LineOutcome.Added }.found?.isByBarcode)

        viewModel.chooseFood(line, yoghurt.id)
        viewModel.matchChosenFood(piece.snapshot)
        val _ = lineWhen("1") { it.found?.isByBarcode == false }
    }

    @Test
    fun suggestedFood_isMatchedInOneStep_orAskedForItsSize() = runTest {
        koin.get<UserProductService>().handle(ownYoghurt.id, UserProductCommand.Create(ownYoghurt))
        storeLine("1", name = "Rolls", barcode = null, amount = 2)
        val suggestion = NameSuggestion.Food(yoghurt.id, "Rolls", isUnsure = false)
        val line = line("1") { it is LineOutcome.Unmatched }.copy(suggestion = suggestion)
        suspend fun confirmWith(size: AbsoluteQuantity?) {
            chosenFood = RemoteData.Success(foodToAdd(yoghurt, null, size, isLiquid = false))
            loadSuggested(suggestion)
            viewModel.confirmSuggestedFood(line)
        }

        // Remote products can have a size of zero.
        listOf(null, 0.grams.toAbsoluteQuantity()).forEach {
            confirmWith(it)
            assertNotNull(viewModel.chosenFood.value, "$it")
            viewModel.closeChosenFood()
        }

        confirmWith(ownYoghurt.packageQuantity)
        assertNull(viewModel.chosenFood.value)
        val added = line("1") { it is LineOutcome.Added }.outcome as LineOutcome.Added
        assertEquals(800.0, added.food.quantity.absoluteQuantity.forceWeight().grams)
    }

    @Test
    fun suggestedWeighedFood_takesTheWeightOfTheReceipt() = runTest {
        koin.get<UserProductService>().handle(ownYoghurt.id, UserProductCommand.Create(ownYoghurt))
        storeLine("1", name = "Cheese", barcode = null, amount = 2, unit = "KG")

        val suggestion = NameSuggestion.Food(yoghurt.id, "Cheese", isUnsure = false)
        val line = line("1") { it is LineOutcome.Unmatched }.copy(suggestion = suggestion)
        chosenFood = RemoteData.Success(foodToAdd(yoghurt, null, null, isLiquid = false))
        loadSuggested(suggestion)

        viewModel.confirmSuggestedFood(line)

        val added = line("1") { it is LineOutcome.Added }.outcome as LineOutcome.Added
        assertEquals(2000.0, added.food.quantity.absoluteQuantity.forceWeight().grams)
        // The size of a pack is not the weight that the food starts with.
        val match = koin.get<ReceiptFoodService>().observe().first().matches.values.single()
        assertNull((match as ProductMatch.Food).pieceQuantity)
    }

    @Test
    fun suggestedFoodOfTheLineBefore_isNotConfirmedForAnotherLine() = runTest {
        storeLine("1", name = "Rolls", barcode = null)
        val before = NameSuggestion.Food(yoghurt.id, "Yoghurt", isUnsure = false)
        val rolls = before.copy(id = FoodSnapshotId.OpenFoodFacts("590"))
        val line = line("1") { it is LineOutcome.Unmatched }.copy(suggestion = rolls)
        chosenFood = RemoteData.Success(foodToAdd(yoghurt, null, null, isLiquid = false))

        loadSuggested(before)
        viewModel.confirmSuggestedFood(line)
        assertNull(viewModel.chosenFood.value)

        loadSuggested(rolls)
        viewModel.confirmSuggestedFood(line)
        assertNotNull(viewModel.chosenFood.value)
    }

    @Test
    fun suggestedPublicFood_givesWayToAnOwnProductMadeLater() = runTest {
        val suggestion =
            NameSuggestion.Food(FoodSnapshotId.OpenFoodFacts("012345678905"), "Yoghurt", false)
        viewModel.loadSuggestedFood(suggestion)
        // Written the other way, as some scanners do.
        ownProducts["0012345678905"] = FoodSnapshotId.UserProduct(ownYoghurt.id.value)
        viewModel.loadSuggestedFood(suggestion)

        assertEquals(
            listOf(suggestion.id, FoodSnapshotId.UserProduct(ownYoghurt.id.value)),
            loadedIds,
        )
    }

    @Test
    fun suggestedFood_thatCannotBeLoadedOrHasNoCalories_cannotBeConfirmed() = runTest {
        val suggestion = NameSuggestion.Food(yoghurt.id, "Yoghurt", isUnsure = false)
        val withoutCalories = yoghurt.copy(nutritionFacts = NutritionFacts())

        listOf(
                RemoteData.NotFound,
                RemoteData.Success(foodToAdd(withoutCalories, null, null, isLiquid = false)),
            )
            .forEach {
                chosenFood = it
                viewModel.loadSuggestedFood(suggestion)
                assertEquals(
                    SuggestedFood(suggestion, isLoading = false, food = null),
                    viewModel.suggestedFood.first { food -> food?.isLoading == false },
                )
            }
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

    private suspend fun loadSuggested(suggestion: NameSuggestion.Food) {
        viewModel.loadSuggestedFood(suggestion)
        val _ = viewModel.suggestedFood.first { it?.isLoading == false }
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
    ) =
        storeLine(
            receiptNumber,
            name = "Yoghurt",
            barcode = ownYoghurt.barcode?.value,
            connectedAt = connectedAt,
            needsConfirmation = needsConfirmation,
        )

    private suspend fun storeLine(
        receiptNumber: String,
        name: String,
        barcode: String?,
        amount: Int = 1,
        unit: String = "SZT",
        connectedAt: Instant = Instant.parse("2026-01-01T00:00:00Z"),
        needsConfirmation: Boolean = false,
    ) {
        val receipt =
            ReceiptDownloadedEvent(
                ReceiptId(Shop.Biedronka, receiptNumber),
                """{"date": "2026-01-10T17:00:00", "total_price": 5.0, "items":
                    [{"name": "$name", "ean": "${barcode.orEmpty()}", "quantity": $amount,
                    "measure_unit": "$unit", "total_price_without_discount": 5.0}]}""",
                connectedAt,
                needsConfirmation,
            )
        eventStore.publishAll(mapOf("ShopReceipts" to listOf(receipt)))
    }

    /** The line of the receipt, when it has become this. In real time, like the work before. */
    private suspend fun line(receiptNumber: String, condition: (LineOutcome) -> Boolean) =
        lineWhen(receiptNumber) { condition(it.outcome) }

    private suspend fun lineWhen(
        receiptNumber: String,
        condition: (LineUiState) -> Boolean,
    ): LineUiState {
        fun ShopReceiptsUiState.line() =
            receipts.readable.find { it.id.number == receiptNumber }?.lines?.single()
        val state =
            withContext(Dispatchers.Default) {
                withTimeoutOrNull(5.seconds) {
                    state { state -> state.line()?.let(condition) == true }
                }
            }
        return assertNotNull(state?.line(), "It stays ${viewModel.uiState.value?.line()}")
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
