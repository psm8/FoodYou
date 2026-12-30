package io.github.psm8.kcalibi.features.shopreceipts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.onError
import com.maksimowiczm.foodyou.common.onSuccess
import io.github.psm8.kcalibi.shopreceipts.BarcodeFinder
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnectionService
import io.github.psm8.kcalibi.shopreceipts.BiedronkaError
import io.github.psm8.kcalibi.shopreceipts.BiedronkaLogin
import io.github.psm8.kcalibi.shopreceipts.BiedronkaReceiptDownloader
import io.github.psm8.kcalibi.shopreceipts.barcodesToLookUp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val RECEIPTS_TO_TEST = 10

internal class BiedronkaTestViewModel(
    private val connection: BiedronkaConnectionService,
    private val downloader: BiedronkaReceiptDownloader,
    private val barcodeFinder: BarcodeFinder,
) : ViewModel() {
    val uiState: StateFlow<BiedronkaTestUiState>
        field = MutableStateFlow(BiedronkaTestUiState())

    /** Null when the user has not logged in. */
    val connectionTimes: StateFlow<ConnectionTimes?> =
        connection
            .observe()
            .map { saved -> saved?.let { ConnectionTimes(it.connectedAt, it.refreshedAt) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun openLogin() = uiState.update { it.copy(login = BiedronkaLogin(), error = null) }

    fun closeLogin() = uiState.update { it.copy(login = null) }

    fun finishLogin(redirect: String) {
        // The page can report the same redirect twice, but its code works once.
        val login = uiState.value.login ?: return
        closeLogin()
        askShop { connection.connect(login, redirect) }
    }

    fun refreshLogin() = askShop { connection.refresh() }

    fun download() = askShop {
        downloader.downloadNewest(RECEIPTS_TO_TEST).onSuccess { downloaded ->
            uiState.update {
                it.copy(
                    isDownloaded = true,
                    receipts = downloaded.receipts,
                    unreadable = downloaded.unreadable,
                    notFood = emptySet(),
                )
            }
        }
    }

    fun setFood(line: LinePosition, isFood: Boolean) = uiState.update {
        it.copy(notFood = if (isFood) it.notFood - line else it.notFood + line)
    }

    /** Looks up what has no answer yet, so it also repeats failed lookups. */
    fun lookUpBarcodes() {
        val state = uiState.value
        if (state.lookupsLeft != null) return
        val barcodes = barcodesToLookUp(state.foodLines, state.results)
        uiState.update { it.copy(lookupsLeft = barcodes.size) }
        viewModelScope.launch {
            barcodes.forEachIndexed { index, barcode ->
                val result = barcodeFinder.find(barcode)
                uiState.update {
                    it.copy(
                        results = it.results + (barcode to result),
                        lookupsLeft = barcodes.size - index - 1,
                    )
                }
            }
            uiState.update { it.copy(lookupsLeft = null) }
        }
    }

    private fun askShop(request: suspend () -> Result<*, BiedronkaError>) {
        if (uiState.value.isBusy) return
        uiState.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch {
            val _ = request().onError { error -> uiState.update { it.copy(error = error) } }
            uiState.update { it.copy(isBusy = false) }
        }
    }
}
