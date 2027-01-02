package io.github.psm8.kcalibi.features.shopreceipts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.getOrNull
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import io.github.psm8.kcalibi.capabilities.foodtoadd.FoodToAdd
import io.github.psm8.kcalibi.capabilities.foodtoadd.foodToAdd
import io.github.psm8.kcalibi.capabilities.foodtoadd.scannedFoodId
import io.github.psm8.kcalibi.features.assumedeating.UnchosenUsePeriodsQuery
import io.github.psm8.kcalibi.receiptmatching.NameSuggestion
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnectionRepository
import io.github.psm8.kcalibi.shopreceipts.BiedronkaLogin
import io.github.psm8.kcalibi.shopreceipts.BiedronkaReceiptService
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import io.github.psm8.kcalibi.shopreceipts.ProductMatch
import io.github.psm8.kcalibi.shopreceipts.ReceiptFoodService
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface MatchUiEvent {
    data object FoodUnavailable : MatchUiEvent

    data class NoCalories(val food: FoodSnapshot) : MatchUiEvent

    /** The line itself keeps what became of it. */
    data class CountsLater(val food: FoodSnapshot) : MatchUiEvent
}

internal class ShopReceiptsViewModel(
    private val receiptService: BiedronkaReceiptService,
    connectionRepository: BiedronkaConnectionRepository,
    private val receiptFoodService: ReceiptFoodService,
    unchosenUsePeriodsQuery: UnchosenUsePeriodsQuery,
    private val loadFood: suspend (FoodSnapshotId.Tracked) -> RemoteData<FoodToAdd>,
    private val findUserProduct: suspend (barcode: String) -> FoodSnapshotId.UserProduct?,
) : ViewModel() {
    private val login = MutableStateFlow(LoginUiState())
    private val unticked = MutableStateFlow(emptySet<ReceiptId>())
    private val lineTicks = MutableStateFlow(emptyMap<ReceiptLineId, Boolean>())

    init {
        // The user can have allowed Open Food Facts since the last lookup.
        receiptFoodService.addFood()
    }

    // All receipts are read each time, which would hold up the screen.
    private val receipts =
        combine(
                receiptService.observeReceipts(),
                receiptFoodService.observe(),
                receiptFoodService.notLookedUp,
                unchosenUsePeriodsQuery.observe(),
                combine(unticked, lineTicks, ::Pair),
            ) { stored, food, notLookedUp, unchosenUsePeriods, (unticked, lineTicks) ->
                receiptsUiState(
                    stored,
                    food,
                    notLookedUp,
                    unchosenUsePeriods,
                    unticked,
                    lineTicks,
                )
            }
            .flowOn(Dispatchers.Default)

    /** Null until it is loaded. */
    val uiState: StateFlow<ShopReceiptsUiState?> =
        combine(
                login,
                connectionRepository.observe(),
                receiptService.isDownloading,
                receipts,
                receiptService.observeAskBeforeAdding(),
                ::shopReceiptsUiState,
            )
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val chosenFood: StateFlow<ChosenFood?>
        field = MutableStateFlow<ChosenFood?>(null)

    val suggestedFood: StateFlow<SuggestedFood?>
        field = MutableStateFlow<SuggestedFood?>(null)

    private val eventChannel = Channel<MatchUiEvent>()
    val uiEvents = eventChannel.receiveAsFlow()

    private var loadJob: Job? = null
    private var suggestionJob: Job? = null

    fun openLogin() = login.update { LoginUiState(page = BiedronkaLogin()) }

    fun closeLogin() = login.update { it.copy(page = null) }

    fun finishLogin(redirect: String) {
        // The page can report the same redirect twice, but its code works once.
        val page = login.value.page ?: return
        login.update { LoginUiState(isRunning = true) }
        viewModelScope.launch {
            val result = receiptService.connect(page, redirect)
            login.update { LoginUiState(error = (result as? Result.Error)?.error) }
        }
    }

    fun disconnect() {
        login.update { LoginUiState() }
        viewModelScope.launch { receiptService.disconnect() }
    }

    fun checkForReceipts() {
        receiptService.download()
        receiptFoodService.addFood()
    }

    fun setAskBeforeAdding(isOn: Boolean) = receiptService.setAskBeforeAdding(isOn)

    fun tickOffered(receipt: ReceiptId, isTicked: Boolean) = unticked.update {
        if (isTicked) it - receipt else it + receipt
    }

    fun addTicked() {
        val offered = uiState.value?.receipts?.offered.orEmpty().map { it.id }
        // Not from the state above, which can lag behind the last tap.
        val (notChosen, chosen) = offered.partition { it in unticked.value }
        receiptService.chooseOffered(chosen.toSet(), notChosen.toSet())
    }

    fun tickLine(line: ReceiptLineId, isTicked: Boolean) = lineTicks.update {
        it + (line to isTicked)
    }

    /** Only for the lines that are shown, because others can have been looked up since. */
    fun confirm(receipt: ReadableReceipt) {
        // The ticks shown can lag behind the last tap.
        val tapped = lineTicks.value
        val isMine =
            receipt.ticks.mapValues { (number, isTicked) ->
                tapped[ReceiptLineId(receipt.id, number)] ?: isTicked
            }
        receiptFoodService.confirm(receipt.id, isMine)
    }

    fun markNotMine(line: ReceiptLineId) = receiptFoodService.markNotMine(line)

    fun takeBack(line: ReceiptLineId) = receiptFoodService.takeBack(line)

    /** Loads the food, for the user to say what one piece of the [line] holds. */
    fun chooseFood(line: LineUiState, id: FoodSnapshotId.Tracked) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val food = loadFood(id).getOrNull()
            val snapshot = food?.snapshot?.snapshot
            when {
                snapshot == null -> eventChannel.send(MatchUiEvent.FoodUnavailable)
                snapshot.nutritionFacts.energy.value == null ->
                    eventChannel.send(MatchUiEvent.NoCalories(snapshot))
                else -> chosenFood.value = ChosenFood(line, food)
            }
        }
    }

    /**
     * Loads the food with its calories, which the photo server does not know. An own product with
     * the same barcode replaces it, which the server does not know either.
     */
    fun loadSuggestedFood(suggestion: NameSuggestion.Food) {
        suggestionJob?.cancel()
        suggestedFood.value = SuggestedFood(suggestion, isLoading = true)
        suggestionJob = viewModelScope.launch {
            val id = suggestion.id
            val ownOrSuggested =
                if (id is FoodSnapshotId.OpenFoodFacts) scannedFoodId(id.barcode, findUserProduct)
                else id
            val food =
                loadFood(ownOrSuggested).getOrNull()?.takeIf {
                    it.snapshot.nutritionFacts.energy.value != null
                }
            suggestedFood.value = SuggestedFood(suggestion, food = food)
        }
    }

    /** Matches the [line] to the suggested food, or asks first what one piece holds. */
    fun confirmSuggestedFood(line: LineUiState) {
        val food = suggestedFood.value?.takeIfFor(line)?.food ?: return
        if (food.isSizeKnownFor(line.line))
            receiptFoodService.match(line.id, food.snapshot.toProductMatch(line.line.isWeighed))
        else chosenFood.value = ChosenFood(line, food)
    }

    /** Asks for the missing size of the food that was [found] for the [line]. */
    fun enterPackSize(line: LineUiState, found: ProductMatch.Food) {
        loadJob?.cancel()
        val food =
            foodToAdd(found.food, found.servingQuantity, packageQuantity = null, isLiquid = false)
        chosenFood.value = ChosenFood(line, food, found.isByBarcode)
    }

    fun closeChosenFood() {
        chosenFood.value = null
    }

    /** @param piece what one piece of the line holds. */
    fun matchChosenFood(piece: MeasuredFoodSnapshot) {
        val chosen = chosenFood.value ?: return
        val match = piece.toProductMatch(chosen.line.line.isWeighed)
        receiptFoodService.match(chosen.line.id, match.copy(isByBarcode = chosen.isByBarcode))
        closeChosenFood()
        if (chosen.line.outcome !is LineOutcome.Unmatched)
            viewModelScope.launch { eventChannel.send(MatchUiEvent.CountsLater(match.food)) }
    }

    fun matchToNotFood(line: ReceiptLineId) = receiptFoodService.match(line, ProductMatch.NotFood)

    fun correct(line: ReceiptLineId, product: UserProductId) =
        receiptFoodService.correct(line, product)
}
