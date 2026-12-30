package io.github.psm8.kcalibi.features.photologging

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.domain.crypto.encryptString
import com.maksimowiczm.foodyou.common.onError
import com.maksimowiczm.foodyou.common.onSuccess
import io.github.psm8.kcalibi.photologging.domain.PhotoServer
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentials
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentialsRepository
import io.github.psm8.kcalibi.photologging.domain.PhotoServerError
import io.github.psm8.kcalibi.photologging.domain.photoServerAddressOrNull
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
                    uiState.value = PhotoServerUiState()
                    savedEventChannel.send(PhotoServerSavedUiEvent)
                }
                .onError { uiState.value = PhotoServerUiState(error = it) }
        }
    }
}
