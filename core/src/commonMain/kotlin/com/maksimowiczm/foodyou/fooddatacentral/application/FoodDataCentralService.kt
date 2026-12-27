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
import com.maksimowiczm.foodyou.common.onSuccess
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralApiError
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProduct
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProductId
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProductUpdatedEvent
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralRepository
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralSearchParameters
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralSettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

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
                apiKey = settings.apiKey?.decryptString(crypto),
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
        val apiKey =
            try {
                settings.apiKey?.decryptString(crypto)
            } catch (e: Exception) {
                // A backup restores it on another phone, but not the key it is encrypted with.
                logger.e(e) { "Could not decrypt the API key of FoodData Central" }
                return Err(FoodDataCentralApiError.ApiKeyInvalid())
            }
        return repository.searchUnbranded(query, apiKey, onNewProduct = ::notifyUpdated)
    }

    fun count(parameters: FoodDataCentralSearchParameters): Flow<Int> {
        return repository.count(parameters)
    }

    fun observe(id: FoodDataCentralProductId): Flow<RemoteData<FoodDataCentralProduct>> {
        return settingsRepository.observe().distinctUntilChanged().flatMapLatest { settings ->
            repository.observe(
                id = id,
                remoteEnabled = settings.remoteEnabled,
                apiKey = settings.apiKey?.decryptString(crypto),
            )
        }
    }

    suspend fun refresh(
        id: FoodDataCentralProductId
    ): Result<FoodDataCentralProduct, FoodDataCentralApiError> {
        val apiKey = settingsRepository.observe().map { it.apiKey }.first()?.decryptString(crypto)
        return repository.refresh(id, apiKey).onSuccess {
            eventNotifier.notify(FoodDataCentralProductUpdatedEvent(product = it))
        }
    }

    private suspend fun notifyUpdated(products: Set<FoodDataCentralProduct>) {
        if (products.isNotEmpty()) {
            eventNotifier.notify(products.map { FoodDataCentralProductUpdatedEvent(product = it) })
        }
    }
}
