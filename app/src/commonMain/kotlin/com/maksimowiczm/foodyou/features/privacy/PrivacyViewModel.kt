package com.maksimowiczm.foodyou.features.privacy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralSettingsRepository
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSettingsRepository
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentialsRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
) : ViewModel() {
    private val _foodSearchPreferences =
        combine(foodDataCentral.observe(), openFoodFacts.observe(), photoServer.observe()) {
            usda,
            off,
            photoServer ->
            PrivacyPreferences(
                allowOpenFoodFacts = off.remoteEnabled,
                allowFoodDataCentralUSDA = usda.remoteEnabled,
                isOpenFoodFactsSignedIn = off.credentials != null,
                isPhotoServerSetUp = photoServer != null,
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
        viewModelScope.launch { photoServer.save(null) }
    }
}
