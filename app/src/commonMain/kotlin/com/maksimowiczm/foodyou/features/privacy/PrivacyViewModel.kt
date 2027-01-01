package com.maksimowiczm.foodyou.features.privacy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralSettingsRepository
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSettingsRepository
import io.github.psm8.kcalibi.photologging.application.PhotoUpdateService
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentialsRepository
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdate
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class PrivacyViewModel(
    private val openFoodFacts: OpenFoodFactsSettingsRepository,
    private val foodDataCentral: FoodDataCentralSettingsRepository,
    private val photoServer: PhotoServerCredentialsRepository,
    private val photoUpdates: PhotoUpdateService,
) : ViewModel() {
    private val hasDeletedReceipts = MutableStateFlow(false)
    private var deletion: Job? = null

    private val _foodSearchPreferences =
        combine(
            foodDataCentral.observe(),
            openFoodFacts.observe(),
            photoServer.observe(),
            photoUpdates.observeWaiting(),
            hasDeletedReceipts,
        ) { usda, off, photoServer, waiting, hasDeletedReceipts ->
            PrivacyPreferences(
                allowOpenFoodFacts = off.remoteEnabled,
                allowFoodDataCentralUSDA = usda.remoteEnabled,
                isOpenFoodFactsSignedIn = off.credentials != null,
                isPhotoServerSetUp = photoServer != null,
                isDeletingPhotos = PhotoUpdate.DeleteAll in waiting,
                receiptsDeletion =
                    when {
                        PhotoUpdate.DeleteLineMatches in waiting -> ReceiptsDeletion.Waiting
                        hasDeletedReceipts -> ReceiptsDeletion.Done
                        else -> null
                    },
            )
        }

    val foodSearchPreferences =
        _foodSearchPreferences.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(2_000),
            initialValue = runBlocking { _foodSearchPreferences.first() },
        )

    fun setFoodSearchPreferences(
        allowOpenFoodFacts: Boolean? = null,
        allowFoodDataCentralUSDA: Boolean? = null,
    ) {
        viewModelScope.launch {
            val jobs =
                listOfNotNull(
                    allowOpenFoodFacts?.let {
                        async {
                            openFoodFacts.update { it.copy(remoteEnabled = allowOpenFoodFacts) }
                        }
                    },
                    allowFoodDataCentralUSDA?.let {
                        async {
                            foodDataCentral.update {
                                it.copy(remoteEnabled = allowFoodDataCentralUSDA)
                            }
                        }
                    },
                )

            awaitAll(*jobs.toTypedArray())
        }
    }

    fun signOutFromOpenFoodFacts() {
        viewModelScope.launch { openFoodFacts.update { it.copy(credentials = null) } }
    }

    fun removePhotoServer() {
        // What waited is dropped with the server, which does not mean that it was deleted.
        deletion?.cancel()
        hasDeletedReceipts.value = false
        viewModelScope.launch { photoUpdates.removeServer() }
    }

    fun deleteAllPhotos() {
        viewModelScope.launch { photoUpdates.add(listOf(PhotoUpdate.DeleteAll)) }
    }

    fun deleteReceipts() {
        deletion?.cancel()
        hasDeletedReceipts.value = false
        deletion = viewModelScope.launch {
            photoUpdates.add(listOf(PhotoUpdate.DeleteLineMatches))
            // It waits until the server has done it.
            val _ = photoUpdates.observeWaiting().first { PhotoUpdate.DeleteLineMatches !in it }
            hasDeletedReceipts.value = true
        }
    }
}
