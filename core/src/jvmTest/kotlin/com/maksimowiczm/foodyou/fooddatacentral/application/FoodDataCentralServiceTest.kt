package com.maksimowiczm.foodyou.fooddatacentral.application

import androidx.paging.LoadState
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.crypto.CryptoAfterRestore
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.domain.crypto.encryptString
import com.maksimowiczm.foodyou.common.domain.search.SearchQuery
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.common.infrastructure.network.TestNetworkConfig
import com.maksimowiczm.foodyou.common.infrastructure.network.UnlimitedRate
import com.maksimowiczm.foodyou.common.infrastructure.network.answeringHttpClient
import com.maksimowiczm.foodyou.common.infrastructure.paging.ShownPages
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralApiError
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProduct
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProductId
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralSearchParameters
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralSettings
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralSettingsRepository
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.FoodDataCentralProductMapper
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.FoodDataCentralRepositoryImpl
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.network.FoodDataCentralRemoteDataSource
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.network.model.SearchFood
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.room.FoodDataCentralDatabase
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.room.FoodDataCentralPagingKeyEntity
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl

class FoodDataCentralServiceTest {
    private val database =
        Room.inMemoryDatabaseBuilder<FoodDataCentralDatabase>()
            .setDriver(BundledSQLiteDriver())
            .build()

    private val settings =
        InMemorySettings(
            FoodDataCentralSettings(
                remoteEnabled = true,
                apiKey = CryptoAfterRestore.encryptedOnAnotherPhone,
            )
        )

    private val requests = mutableListOf<HttpUrl>()

    private val service =
        FoodDataCentralService(
            repository =
                FoodDataCentralRepositoryImpl(
                    networkDataSource =
                        FoodDataCentralRemoteDataSource(
                            client = answeringHttpClient(FOUND_RED_ONION, requests),
                            networkConfig = TestNetworkConfig,
                            rateLimiter = UnlimitedRate,
                            logger = Logger,
                        ),
                    database = database,
                    dao = database.dao,
                    logger = Logger,
                ),
            settingsRepository = settings,
            eventNotifier = InMemoryEventNotifier(),
            crypto = CryptoAfterRestore,
            logger = Logger,
        )

    @AfterTest fun tearDown() = database.close()

    @Test
    fun search_apiKeyFromAnotherPhone_showsStoredFoodAndInvalidKey() = runTest {
        store(STORED_ID, "Onions, raw")
        val shown = ShownPages<FoodDataCentralProduct>()
        val showing = launch { shown.show(service.search(onion, PAGE_SIZE)) }

        val append = shown.awaitStates { it.append is LoadState.Error }.append

        assertIs<FoodDataCentralApiError.ApiKeyInvalid>(assertIs<LoadState.Error>(append).error)
        assertEquals(listOf("Onions, raw"), shown.names())
        assertEquals(emptyList(), requests)
        showing.cancel()
    }

    @Test
    fun search_apiKeyFromAnotherPhoneWithoutRemoteSearches_showsStoredFoodOnly() = runTest {
        settings.update { it.copy(remoteEnabled = false) }
        store(STORED_ID, "Onions, raw")
        val shown = ShownPages<FoodDataCentralProduct>()
        val showing = launch { shown.show(service.search(onion, PAGE_SIZE)) }

        val _ = shown.awaitStates { it.append == LoadState.NotLoading(true) }

        assertEquals(listOf("Onions, raw"), shown.names())
        showing.cancel()
    }

    @Test
    fun search_apiKeyEnteredAgain_findsFoodInTheOpenSearch() = runTest {
        val shown = ShownPages<FoodDataCentralProduct>()
        val showing = launch { shown.show(service.search(onion, PAGE_SIZE)) }
        val _ = shown.awaitStates { it.append is LoadState.Error }

        settings.update {
            it.copy(apiKey = SoftwareEncrypted.encryptString("new key", CryptoAfterRestore))
        }
        val _ = shown.awaitStates { shown.names() == listOf("Onions, red, raw") }

        assertEquals("new key", requests.first().queryParameter("api_key"))
        showing.cancel()
    }

    @Test
    fun observe_storedFoodAndApiKeyFromAnotherPhone_isTheStoredFood() = runTest {
        store(STORED_ID, "Onions, raw")

        val loaded = assertIs<RemoteData.Success<FoodDataCentralProduct>>(load(STORED_ID))

        assertEquals("Onions, raw", loaded.value.name)
    }

    @Test
    fun observe_unknownFoodAndApiKeyFromAnotherPhone_isAnInvalidKey() = runTest {
        val loaded = assertIs<RemoteData.Error<*>>(load(STORED_ID))

        assertIs<FoodDataCentralApiError.ApiKeyInvalid>(loaded.error)
    }

    @Test
    fun observe_apiKeyFromAnotherPhoneWithoutRemoteSearches_isNotFound() = runTest {
        settings.update { it.copy(remoteEnabled = false) }

        assertEquals(RemoteData.NotFound, load(STORED_ID))
    }

    @Test
    fun refresh_apiKeyFromAnotherPhone_isAnInvalidKey() = runTest {
        val refreshed = service.refresh(FoodDataCentralProductId(STORED_ID))

        assertIs<FoodDataCentralApiError.ApiKeyInvalid>(
            assertIs<Result.Error<FoodDataCentralApiError>>(refreshed).error
        )
        assertEquals(emptyList(), requests)
    }

    private suspend fun load(id: Int) =
        service.observe(FoodDataCentralProductId(id)).first { it !is RemoteData.Loading }

    private suspend fun store(id: Int, name: String) {
        val food =
            SearchFood(
                fdcId = id,
                description = name,
                dataType = "Foundation",
                foodNutrients = emptyList(),
            )
        val _ =
            database.dao.insertProductsWithPagingKeys(
                products =
                    listOf(FoodDataCentralProductMapper().foodDataCentralProductEntity(food)),
                keys =
                    listOf(
                        FoodDataCentralPagingKeyEntity(
                            queryString = onion.query.query!!,
                            dataTypes = null,
                            fdcId = id,
                        )
                    ),
            )
    }

    private fun ShownPages<FoodDataCentralProduct>.names() = snapshot().items.map { it.name }

    private class InMemorySettings(settings: FoodDataCentralSettings) :
        FoodDataCentralSettingsRepository {
        private val settings = MutableStateFlow(settings)

        override fun observe() = settings

        override suspend fun save(settings: FoodDataCentralSettings) {
            this.settings.value = settings
        }

        override suspend fun update(
            transform: (FoodDataCentralSettings) -> FoodDataCentralSettings
        ) = settings.update(transform)
    }

    private companion object {
        const val STORED_ID = 1
        const val PAGE_SIZE = 200

        val onion =
            FoodDataCentralSearchParameters(
                query = SearchQuery.Text("onion"),
                orderBy = FoodDataCentralSearchParameters.OrderBy.NameAscending,
                dataTypes = null,
            )

        const val FOUND_RED_ONION =
            """
            {
              "totalHits": 1,
              "currentPage": 1,
              "totalPages": 1,
              "foods": [
                {
                  "fdcId": 2,
                  "description": "Onions, red, raw",
                  "dataType": "Foundation",
                  "foodNutrients": []
                }
              ]
            }
            """
    }
}
