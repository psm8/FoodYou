package com.maksimowiczm.foodyou.common.infrastructure.network

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.network.FoodDataCentralRemoteDataSource
import com.maksimowiczm.foodyou.openfoodfacts.infrastructure.network.OpenFoodFactsApiV1SearchDataSource
import com.maksimowiczm.foodyou.openfoodfacts.infrastructure.network.OpenFoodFactsSearchALiciousDataSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

class AppNameInSearchTest {
    private val names = mutableListOf<String?>()

    /** Notes the name in each request and answers none. */
    private val client =
        HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    names += chain.request().header("User-Agent")
                    throw IOException("offline")
                }
            }
        }

    @Test
    fun search_inEveryFoodDatabase_namesTheApp() = runTest {
        val rate = UnlimitedRate
        val config = TestNetworkConfig

        val _ = runCatching {
            OpenFoodFactsApiV1SearchDataSource(client, rate, config, Logger).search("ham")
        }
        val _ = runCatching {
            OpenFoodFactsSearchALiciousDataSource(client, rate, config, Logger).search("ham")
        }
        val _ = runCatching {
            FoodDataCentralRemoteDataSource(client, config, rate, Logger)
                .queryProducts("ham", 1, 10, "key", null)
        }

        assertEquals<List<String?>>(List(3) { config.userAgent }, names)
    }
}
