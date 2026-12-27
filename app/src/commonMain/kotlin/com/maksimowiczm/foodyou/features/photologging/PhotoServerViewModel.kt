package com.maksimowiczm.foodyou.features.photologging

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.domain.crypto.encryptString
import com.maksimowiczm.foodyou.common.onError
import com.maksimowiczm.foodyou.common.onSuccess
import com.maksimowiczm.foodyou.photologging.application.PhotoUpdateService
import com.maksimowiczm.foodyou.photologging.domain.PhotoServer
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentials
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentialsRepository
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.photoServerAddressOrNull
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

@Immutable
data class PhotoServerUiState(
    val inProgress: Boolean = false,
    val error: PhotoServerError? = null,
)

internal data object PhotoServerSavedUiEvent

internal class PhotoServerViewModel(
    private val server: PhotoServer,
    private val credentialsRepository: PhotoServerCredentialsRepository,
    private val crypto: SoftwareCrypto,
    private val photoUpdates: PhotoUpdateService,
) : ViewModel() {
    private val savedEventChannel = Channel<PhotoServerSavedUiEvent>()
    val savedEvent = savedEventChannel.receiveAsFlow()

    val uiState: StateFlow<PhotoServerUiState>
        field = MutableStateFlow(PhotoServerUiState())

    /**
     * Saves the server only when it accepts the [key].
     *
     * @param address checked with [photoServerAddressOrNull].
     */
    fun save(address: String, key: String) {
        val trimmedKey = key.trim()
        uiState.value = PhotoServerUiState(inProgress = true)

        viewModelScope.launch {
            server
                .checkKey(PhotoServerCredentials.Decrypted(address, trimmedKey))
                .onSuccess {
                    credentialsRepository.save(
                        PhotoServerCredentials(
                            address = SoftwareEncrypted.encryptString(address, crypto),
                            key = SoftwareEncrypted.encryptString(trimmedKey, crypto),
                        )
                    )
                    photoUpdates.sendWaiting()
                    uiState.value = PhotoServerUiState()
                    savedEventChannel.send(PhotoServerSavedUiEvent)
                }
                .onError { uiState.value = PhotoServerUiState(error = it) }
        }
    }
}
