package com.maksimowiczm.foodyou.openfoodfacts.infrastructure

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.infrastructure.network.TestNetworkConfig
import com.maksimowiczm.foodyou.common.infrastructure.network.UnlimitedRate
import com.maksimowiczm.foodyou.common.infrastructure.network.failingHttpClient
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsApiError
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProduct
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProductId
import com.maksimowiczm.foodyou.openfoodfacts.infrastructure.network.OpenFoodFactsApiV1SearchDataSource
import com.maksimowiczm.foodyou.openfoodfacts.infrastructure.network.OpenFoodFactsApiV2ProductDataSource
import com.maksimowiczm.foodyou.openfoodfacts.infrastructure.network.OpenFoodFactsProductNetwork
import com.maksimowiczm.foodyou.openfoodfacts.infrastructure.network.OpenFoodFactsSearchALiciousDataSource
import com.maksimowiczm.foodyou.openfoodfacts.infrastructure.room.OpenFoodFactsDatabase
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class OpenFoodFactsRepositoryImplTest {
    private val database =
        Room.inMemoryDatabaseBuilder<OpenFoodFactsDatabase>()
            .setDriver(BundledSQLiteDriver())
            .build()

    @AfterTest fun tearDown() = database.close()

    @Test
    fun observe_uncachedProductOffline_isUnknownError() = runTest {
        val loaded = repository(IOException("offline")).load("5901234123457")

        assertIs<OpenFoodFactsApiError.Unknown>(assertIs<RemoteData.Error<*>>(loaded).error)
    }

    @Test
    fun observe_cancelledRequest_staysCancelled() = runTest {
        assertFailsWith<CancellationException> {
            repository(CancellationException("cancelled")).load("5901234123457")
        }
    }

    @Test
    fun observe_productCachedWithLeadingZero_isFoundByUpcA() = runTest {
        cache("0012345678905")

        assertEquals("0012345678905", loadCached("012345678905"))
    }

    @Test
    fun observe_productCachedAsUpcA_isFoundByLeadingZero() = runTest {
        cache("012345678905")

        assertEquals("012345678905", loadCached("0012345678905"))
    }

    private suspend fun cache(barcode: String) =
        database.productDao.upsertProduct(
            OpenFoodFactsProductMapper().toEntity(OpenFoodFactsProductNetwork(code = barcode))
        )

    private suspend fun loadCached(barcode: String) =
        assertIs<RemoteData.Success<OpenFoodFactsProduct>>(
                repository(IOException("offline")).load(barcode)
            )
            .value
            .id
            .barcode

    private suspend fun OpenFoodFactsRepositoryImpl.load(barcode: String) =
        observe(OpenFoodFactsProductId(barcode), remoteEnabled = true).first {
            it !is RemoteData.Loading
        }

    private fun repository(networkError: Exception): OpenFoodFactsRepositoryImpl {
        val client = failingHttpClient(networkError)
        return OpenFoodFactsRepositoryImpl(
            productDao = database.productDao,
            pagingKeyV1Dao = database.pagingKeyV1Dao,
            pagingKeySearchALiciousDao = database.pagingKeySearchALiciousDao,
            apiV1Search =
                OpenFoodFactsApiV1SearchDataSource(
                    client,
                    UnlimitedRate,
                    TestNetworkConfig,
                    Logger,
                ),
            apiV2Product =
                OpenFoodFactsApiV2ProductDataSource(
                    client,
                    UnlimitedRate,
                    TestNetworkConfig,
                    Logger,
                ),
            searchALiciousSearch =
                OpenFoodFactsSearchALiciousDataSource(
                    client,
                    UnlimitedRate,
                    TestNetworkConfig,
                    Logger,
                ),
            logger = Logger,
        )
    }
}
