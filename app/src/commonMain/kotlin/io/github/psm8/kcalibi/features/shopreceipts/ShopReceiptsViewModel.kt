package io.github.psm8.kcalibi.features.shopreceipts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.common.onError
import io.github.psm8.kcalibi.shopreceipts.BiedronkaConnectionRepository
import io.github.psm8.kcalibi.shopreceipts.BiedronkaLogin
import io.github.psm8.kcalibi.shopreceipts.BiedronkaReceiptService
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
) : ViewModel() {
    private val login = MutableStateFlow(LoginUiState())

    /** Null until it is loaded. */
    val uiState: StateFlow<ShopReceiptsUiState?> =
        combine(
                login,
                connectionRepository.observe(),
                receiptService.isDownloading,
                // All receipts are read each time, which would hold up the screen.
                receiptService.observeReceipts().flowOn(Dispatchers.Default),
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
            login.update { LoginUiState() }
            val _ = result.onError { error -> login.update { it.copy(error = error) } }
        }
    }

    fun disconnect() {
        login.update { LoginUiState() }
        viewModelScope.launch { receiptService.disconnect() }
    }

    fun checkForReceipts() = receiptService.download()
}
