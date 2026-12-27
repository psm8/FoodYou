package com.maksimowiczm.foodyou.openfoodfacts.application

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.domain.crypto.CryptoAfterRestore
import com.maksimowiczm.foodyou.common.domain.search.SearchQuery
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.common.infrastructure.network.TestNetworkConfig
import com.maksimowiczm.foodyou.common.infrastructure.network.UnlimitedRate
import com.maksimowiczm.foodyou.common.infrastructure.network.answeringHttpClient
import com.maksimowiczm.foodyou.common.infrastructure.paging.ShownPages
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsCredentials
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProduct
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSearchParameters
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSettings
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSettingsRepository
import com.maksimowiczm.foodyou.openfoodfacts.infrastructure.OpenFoodFactsRepositoryImpl
import com.maksimowiczm.foodyou.openfoodfacts.infrastructure.network.OpenFoodFactsApiV1SearchDataSource
import com.maksimowiczm.foodyou.openfoodfacts.infrastructure.network.OpenFoodFactsApiV2ProductDataSource
import com.maksimowiczm.foodyou.openfoodfacts.infrastructure.network.OpenFoodFactsSearchALiciousDataSource
import com.maksimowiczm.foodyou.openfoodfacts.infrastructure.room.OpenFoodFactsDatabase
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

class OpenFoodFactsServiceTest {
    private val database =
        Room.inMemoryDatabaseBuilder<OpenFoodFactsDatabase>()
            .setDriver(BundledSQLiteDriver())
            .build()

    @AfterTest fun tearDown() = database.close()

    @Test
    fun search_loginFromAnotherPhone_findsFoodWithoutLogin() = runTest {
        val parameters =
            OpenFoodFactsSearchParameters(
                query = SearchQuery.Text("skyr"),
                orderBy = OpenFoodFactsSearchParameters.OrderBy.Relevance,
                version = OpenFoodFactsSearchParameters.OpenFoodFactsVersion.ApiV1,
            )
        val shown = ShownPages<OpenFoodFactsProduct>()
        val showing = launch { shown.show(service().search(parameters, pageSize = 50)) }

        val _ = shown.awaitStates {
            shown.snapshot().items.map { it.id.barcode } == listOf("5901234123457")
        }

        showing.cancel()
    }

    private fun service(): OpenFoodFactsService {
        val client =
            answeringHttpClient(
                """
                {
                  "count": 1,
                  "page": 1,
                  "page_size": 50,
                  "products": [{ "code": "5901234123457" }]
                }
                """,
                requests = mutableListOf(),
            )
        return OpenFoodFactsService(
            repository =
                OpenFoodFactsRepositoryImpl(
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
                ),
            settingsRepository = LoginFromAnotherPhone,
            eventNotifier = InMemoryEventNotifier(),
            crypto = CryptoAfterRestore,
            logger = Logger,
        )
    }

    private object LoginFromAnotherPhone : OpenFoodFactsSettingsRepository {
        override fun observe() =
            flowOf(
                OpenFoodFactsSettings(
                    remoteEnabled = true,
                    credentials =
                        OpenFoodFactsCredentials(
                            login = CryptoAfterRestore.encryptedOnAnotherPhone,
                            password = CryptoAfterRestore.encryptedOnAnotherPhone,
                        ),
                )
            )

        override suspend fun save(settings: OpenFoodFactsSettings) = error("Not used")

        override suspend fun update(transform: (OpenFoodFactsSettings) -> OpenFoodFactsSettings) =
            error("Not used")
    }
}
