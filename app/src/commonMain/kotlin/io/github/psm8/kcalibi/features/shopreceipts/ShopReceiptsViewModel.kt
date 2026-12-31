package io.github.psm8.kcalibi.features.shopreceipts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.common.Result
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnectionRepository
import io.github.psm8.kcalibi.shopreceipts.BiedronkaLogin
import io.github.psm8.kcalibi.shopreceipts.BiedronkaReceiptService
import io.github.psm8.kcalibi.shopreceipts.ReceiptFoodService
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class ShopReceiptsViewModel(
    private val receiptService: BiedronkaReceiptService,
    connectionRepository: BiedronkaConnectionRepository,
    private val receiptFoodService: ReceiptFoodService,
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
                unticked,
                lineTicks,
                ::receiptsUiState,
            )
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
}
