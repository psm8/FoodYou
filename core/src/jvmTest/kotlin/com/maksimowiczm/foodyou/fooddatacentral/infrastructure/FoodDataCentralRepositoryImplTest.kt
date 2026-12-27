package com.maksimowiczm.foodyou.fooddatacentral.infrastructure

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.getOrNull
import com.maksimowiczm.foodyou.common.infrastructure.network.TestNetworkConfig
import com.maksimowiczm.foodyou.common.infrastructure.network.UnlimitedRate
import com.maksimowiczm.foodyou.common.infrastructure.network.failingHttpClient
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProduct
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProductId
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.network.FoodDataCentralRemoteDataSource
import com.maksimowiczm.foodyou.fooddatacentral.infrastructure.room.FoodDataCentralDatabase
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

class FoodDataCentralRepositoryImplTest {
    private val database =
        Room.inMemoryDatabaseBuilder<FoodDataCentralDatabase>()
            .setDriver(BundledSQLiteDriver())
            .build()

    private val requests = mutableListOf<HttpUrl>()

    @AfterTest fun tearDown() = database.close()

    @Test
    fun observe_uncachedProductOffline_isError() = runTest {
        assertIs<RemoteData.Error<*>>(load(IOException("offline")))
    }

    @Test
    fun observe_cancelledRequest_staysCancelled() = runTest {
        assertFailsWith<CancellationException> { load(CancellationException("cancelled")) }
    }

    @Test
    fun observe_productWithAHeadingAmongItsNutrients_isLoaded() = runTest {
        val answer =
            """
            {
              "fdcId": 1,
              "description": "Tomato, roma",
              "dataType": "Foundation",
              "foodNutrients": [
                { "nutrient": { "number": "951", "name": "Proximates" } },
                {
                  "nutrient": { "number": "203", "name": "Protein", "unitName": "g" },
                  "amount": 0.7
                }
              ]
            }
            """

        val loaded = load(answeringHttpClient(answer))

        assertIs<RemoteData.Success<FoodDataCentralProduct>>(loaded, "$loaded")
        assertEquals(0.7, loaded.value.nutritionFacts.proteins.value?.grams)
    }

    @Test
    fun searchUnbranded_redOnion_asksForAllWordsInEveryDataTypeButBranded() = runTest {
        val _ = repository(answeringHttpClient(foundOnion)).searchUnbranded("red onion", null) {}

        val request = requests.single()
        assertEquals("red onion", request.queryParameter("query"))
        assertEquals("true", request.queryParameter("requireAllWords"))
        assertEquals(
            "Foundation,Survey (FNDDS),SR Legacy",
            request.queryParameter("dataType"),
        )
    }

    @Test
    fun searchUnbranded_foundOnion_isStoredSoThatPickingItNeedsNoRequest() = runTest {
        val new = mutableListOf<String>()
        val client = answeringHttpClient(foundOnion)

        val found = repository(client).searchUnbranded("onion", null) { new += it.map { it.name } }

        assertEquals(listOf("Onions, red, raw"), found.getOrNull()?.map { it.name })
        assertEquals(listOf("Onions, red, raw"), new)
        assertEquals("Onions, red, raw", load(client).getOrNull()?.name)
        assertEquals(1, requests.size)
    }

    @Test
    fun searchUnbranded_offline_isAnError() = runTest {
        val offline = IOException("offline")

        assertEquals(
            Err(offline),
            repository(failingHttpClient(offline)).searchUnbranded("onion", null) {},
        )
    }

    private val foundOnion =
        """
        {
          "totalHits": 1,
          "currentPage": 1,
          "totalPages": 1,
          "foods": [
            {
              "fdcId": 1,
              "description": "Onions, red, raw",
              "dataType": "Foundation",
              "foodNutrients": []
            }
          ]
        }
        """

    private suspend fun load(networkError: Exception) = load(failingHttpClient(networkError))

    private suspend fun load(client: HttpClient) =
        repository(client)
            .observe(FoodDataCentralProductId(1), remoteEnabled = true, apiKey = null)
            .first { it !is RemoteData.Loading }

    private fun repository(client: HttpClient) =
        FoodDataCentralRepositoryImpl(
            networkDataSource =
                FoodDataCentralRemoteDataSource(
                    client = client,
                    networkConfig = TestNetworkConfig,
                    rateLimiter = UnlimitedRate,
                    logger = Logger,
                ),
            database = database,
            dao = database.dao,
            logger = Logger,
        )

    /** Answers every request with this [json] without a network. */
    private fun answeringHttpClient(json: String) =
        HttpClient(OkHttp) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            engine {
                addInterceptor { chain ->
                    requests += chain.request().url
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Type", "application/json")
                        .body(json.toResponseBody())
                        .build()
                }
            }
        }
}
