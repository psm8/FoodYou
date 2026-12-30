package io.github.psm8.kcalibi.shopreceipts

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.NutrientValue.Companion.toNutrientValue
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.kilocalories
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.openfoodfacts.application.OpenFoodFactsService
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsApiError
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsCredentials
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProduct
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProductId
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsRepository
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSearchParameters
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSettings
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSettingsRepository
import io.github.psm8.kcalibi.photologging.ReversingCrypto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

class BarcodeFinderTest {
    private val rateLimited = RemoteData.Error(OpenFoodFactsApiError.RateLimitExceeded(), null)
    private val serverError =
        RemoteData.Error(OpenFoodFactsApiError.Unknown(Exception("HTTP 500")), null)

    @Test
    fun find_product_saysWhetherItHasCaloriesAndAPackSize() = runTest {
        assertEquals(
            BarcodeResult.Found(hasCalories = true, hasPackSize = false),
            find(RemoteData.Success(product(kcal = 60.0, pack = null))),
        )
        assertEquals(
            BarcodeResult.Found(hasCalories = false, hasPackSize = true),
            find(RemoteData.Success(product(kcal = null, pack = "400 g"))),
        )
    }

    @Test
    fun find_noProductOrNoAnswer_tellsNotFoundFromFailed() = runTest {
        assertEquals(BarcodeResult.NotFound, find(RemoteData.NotFound))
        assertEquals(BarcodeResult.Failed, find(serverError))
    }

    @Test
    fun find_requestsToOpenFoodFactsNotAllowed_isFailedNotNotFound() = runTest {
        assertEquals(BarcodeResult.Failed, find(RemoteData.NotFound, remoteEnabled = false))
    }

    @Test
    fun find_limitReached_waitsForAFreeSlot() = runTest {
        // A slot is free again a minute after it was used.
        val answers = List(12) { rateLimited } + RemoteData.NotFound

        assertEquals(BarcodeResult.NotFound, find(*answers.toTypedArray()))
    }

    @Test
    fun find_limitNeverFree_isFailed() = runTest {
        assertEquals(BarcodeResult.Failed, find(*Array(100) { rateLimited }))
    }

    /** Looks up a barcode that Open Food Facts gives [answers] for, one for each request. */
    private suspend fun find(
        vararg answers: RemoteData<OpenFoodFactsProduct>,
        remoteEnabled: Boolean = true,
    ): BarcodeResult {
        val settings = FakeSettings(OpenFoodFactsSettings(remoteEnabled))
        val service =
            OpenFoodFactsService(
                FakeOpenFoodFacts(answers.toList()),
                settings,
                InMemoryEventNotifier(),
                ReversingCrypto,
                Logger,
            )
        return BarcodeFinder(service, settings).find(Barcode("5900000000001"))
    }

    private fun product(kcal: Double?, pack: String?) =
        OpenFoodFactsProduct(
            id = OpenFoodFactsProductId("5900000000001"),
            name = FoodName(english = "Skyr", fallback = "Skyr"),
            brand = null,
            nutritionFacts =
                NutritionFacts(
                    proteins = 10.grams.toNutrientValue(),
                    energy = kcal?.kilocalories.toNutrientValue(),
                ),
            servingQuantity = null,
            packageQuantity = pack?.let(AbsoluteQuantity::parseOrNull),
            thumbnail = null,
            image = null,
            source = "",
        )
}

private class FakeOpenFoodFacts(answers: List<RemoteData<OpenFoodFactsProduct>>) :
    OpenFoodFactsRepository {
    private val answers = answers.iterator()

    override fun observe(id: OpenFoodFactsProductId, remoteEnabled: Boolean) = flow {
        emit(RemoteData.Loading(null))
        emit(answers.next())
    }

    override fun search(
        parameters: OpenFoodFactsSearchParameters,
        pageSize: Int,
        remoteEnabled: Boolean,
        credentials: OpenFoodFactsCredentials.Decrypted?,
        onNewProduct: suspend (Set<OpenFoodFactsProduct>) -> Unit,
    ) = error("Not used")

    override fun count(parameters: OpenFoodFactsSearchParameters) = error("Not used")

    override suspend fun refresh(id: OpenFoodFactsProductId) = error("Not used")
}

private class FakeSettings(private val settings: OpenFoodFactsSettings) :
    OpenFoodFactsSettingsRepository {
    override fun observe(): Flow<OpenFoodFactsSettings> = flowOf(settings)

    override suspend fun save(settings: OpenFoodFactsSettings) = error("Not used")

    override suspend fun update(transform: (OpenFoodFactsSettings) -> OpenFoodFactsSettings) =
        error("Not used")
}
