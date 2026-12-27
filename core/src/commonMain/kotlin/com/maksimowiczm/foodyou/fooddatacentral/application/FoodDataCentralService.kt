package com.maksimowiczm.foodyou.fooddatacentral.application

import androidx.paging.PagingData
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.domain.crypto.decryptString
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.fold
import com.maksimowiczm.foodyou.common.onSuccess
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralApiError
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProduct
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProductId
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProductUpdatedEvent
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralRepository
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralSearchParameters
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralSettings
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralSettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest

class FoodDataCentralService(
    private val repository: FoodDataCentralRepository,
    private val settingsRepository: FoodDataCentralSettingsRepository,
    private val eventNotifier: EventNotifier,
    private val crypto: SoftwareCrypto,
    private val logger: Logger,
) {
    fun search(
        parameters: FoodDataCentralSearchParameters,
        pageSize: Int,
    ): Flow<PagingData<FoodDataCentralProduct>> {
        return settingsRepository.observe().flatMapLatest { settings ->
            repository.search(
                parameters = parameters,
                pageSize = pageSize,
                remoteEnabled = settings.remoteEnabled,
                apiKey = decryptApiKey(settings),
                onNewProduct = ::notifyUpdated,
            )
        }
    }

    /**
     * The first foods without a brand, such as fruit, that have all words of the [query]. None when
     * the user does not allow remote searches.
     */
    suspend fun searchUnbranded(query: String): Result<List<FoodDataCentralProduct>, Exception> {
        val settings = settingsRepository.observe().first()
        if (!settings.remoteEnabled) return Ok(emptyList())
        return decryptApiKey(settings)
            .fold(
                onSuccess = { repository.searchUnbranded(query, it, ::notifyUpdated) },
                onError = { Err(it) },
            )
    }

    fun count(parameters: FoodDataCentralSearchParameters): Flow<Int> {
        return repository.count(parameters)
    }

    fun observe(id: FoodDataCentralProductId): Flow<RemoteData<FoodDataCentralProduct>> {
        return settingsRepository.observe().distinctUntilChanged().flatMapLatest { settings ->
            repository.observe(
                id = id,
                remoteEnabled = settings.remoteEnabled,
                apiKey = decryptApiKey(settings),
            )
        }
    }

    suspend fun refresh(
        id: FoodDataCentralProductId
    ): Result<FoodDataCentralProduct, FoodDataCentralApiError> {
        return decryptApiKey(settingsRepository.observe().first())
            .fold(onSuccess = { repository.refresh(id, it) }, onError = { Err(it) })
            .onSuccess { eventNotifier.notify(FoodDataCentralProductUpdatedEvent(product = it)) }
    }

    private fun decryptApiKey(
        settings: FoodDataCentralSettings
    ): Result<String?, FoodDataCentralApiError> =
        try {
            Ok(settings.apiKey?.decryptString(crypto))
        } catch (e: Exception) {
            // A backup restores it on another phone, but not the key it is encrypted with.
            logger.e(e) { "Could not decrypt the API key of FoodData Central" }
            Err(FoodDataCentralApiError.ApiKeyInvalid())
        }

    private suspend fun notifyUpdated(products: Set<FoodDataCentralProduct>) {
        if (products.isNotEmpty()) {
            eventNotifier.notify(products.map { FoodDataCentralProductUpdatedEvent(product = it) })
        }
    }
}
