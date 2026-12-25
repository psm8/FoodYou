package com.maksimowiczm.foodyou.fooddatacentral.infrastructure

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.infrastructure.network.TestNetworkConfig
import com.maksimowiczm.foodyou.common.infrastructure.network.UnlimitedRate
import com.maksimowiczm.foodyou.common.infrastructure.network.failingHttpClient
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProductId
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.network.FoodDataCentralRemoteDataSource
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.room.FoodDataCentralDatabase
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class FoodDataCentralRepositoryImplTest {
    private val database =
        Room.inMemoryDatabaseBuilder<FoodDataCentralDatabase>()
            .setDriver(BundledSQLiteDriver())
            .build()

    @AfterTest fun tearDown() = database.close()

    @Test
    fun observe_uncachedProductOffline_isError() = runTest {
        assertIs<RemoteData.Error<*>>(load(IOException("offline")))
    }

    @Test
    fun observe_cancelledRequest_staysCancelled() = runTest {
        assertFailsWith<CancellationException> { load(CancellationException("cancelled")) }
    }

    private suspend fun load(networkError: Exception) =
        FoodDataCentralRepositoryImpl(
                networkDataSource =
                    FoodDataCentralRemoteDataSource(
                        client = failingHttpClient(networkError),
                        networkConfig = TestNetworkConfig,
                        rateLimiter = UnlimitedRate,
                        logger = Logger,
                    ),
                database = database,
                dao = database.dao,
                logger = Logger,
            )
            .observe(FoodDataCentralProductId(1), remoteEnabled = true, apiKey = null)
            .first { it !is RemoteData.Loading }
}
