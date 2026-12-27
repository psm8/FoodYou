package com.maksimowiczm.foodyou.photologging.application

import androidx.paging.PagingData
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.fooddatacentral.application.FoodDataCentralService
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralApiError
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProduct
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProductId
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralRepository
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralSearchParameters
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralSettings
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralSettingsRepository
import com.maksimowiczm.foodyou.swissfoodcomposition.domain.SwissFoodCompositionProduct
import com.maksimowiczm.foodyou.swissfoodcomposition.domain.SwissFoodCompositionProductId
import com.maksimowiczm.foodyou.swissfoodcomposition.domain.SwissFoodCompositionRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

class LooseFoodFinderTest {
    private val builtIn =
        FakeSwissFoodCompositionRepository(
            1L to FoodName(english = "Tomato, raw", german = "Tomate, roh", fallback = "Tomate"),
            2L to FoodName(english = "Lime soda", german = "Limonade", fallback = "Limonade"),
        )
    private val foodDataCentral = FakeFoodDataCentralRepository {
        listOf(product(3, "Tomatoes, raw"), product(4, "Limes, raw"))
    }

    @Test
    fun find_tomatoInBothDatabases_isTheBuiltInOneAndAsksNobodyElse() = runTest {
        assertEquals(listOf(FoodSnapshotId.SwissFoodComposition(1)), find("tomato"))
        assertEquals(emptyList(), foodDataCentral.queries)
    }

    @Test
    fun find_limeMissingInTheBuiltInDatabase_isFoundInFoodDataCentral() = runTest {
        assertEquals(listOf(FoodSnapshotId.FoodDataCentral(4)), find("lime"))
    }

    @Test
    fun find_remoteSearchesNotAllowed_doesNotAskFoodDataCentral() = runTest {
        assertEquals(emptyList(), find("lime", remoteEnabled = false))
        assertEquals(emptyList(), foodDataCentral.queries)
    }

    @Test
    fun find_foodDataCentralFails_findsNothing() = runTest {
        val failing = FakeFoodDataCentralRepository {
            throw FoodDataCentralApiError.RateLimitExceeded()
        }

        assertEquals(emptyList(), find("lime", foodDataCentral = failing))
    }

    private suspend fun find(
        name: String,
        foodDataCentral: FoodDataCentralRepository = this.foodDataCentral,
        remoteEnabled: Boolean = true,
    ) =
        LooseFoodFinder(
                builtIn,
                FoodDataCentralService(
                    foodDataCentral,
                    FixedSettings(FoodDataCentralSettings(remoteEnabled, apiKey = null)),
                    InMemoryEventNotifier(),
                    NoCrypto,
                ),
                Logger,
            )
            .find(name)
            .map { it.id }

    private fun product(id: Int, name: String) =
        FoodDataCentralProduct(
            id = FoodDataCentralProductId(id),
            name = name,
            brand = null,
            barcode = null,
            source = "",
            nutritionFacts = NutritionFacts(),
            servingQuantity = null,
            packageQuantity = null,
        )

    private class FakeSwissFoodCompositionRepository(vararg names: Pair<Long, FoodName>) :
        SwissFoodCompositionRepository {
        private val names = names.associate { (id, name) ->
            SwissFoodCompositionProductId(id) to name
        }

        override suspend fun names() = names

        override fun search(
            query: String?,
            pageSize: Int,
            languageCode: String,
        ): Flow<PagingData<SwissFoodCompositionProduct>> = error("Not used")

        override fun count(query: String?): Flow<Int> = error("Not used")

        override fun observe(
            id: SwissFoodCompositionProductId
        ): Flow<SwissFoodCompositionProduct?> = error("Not used")
    }

    private class FakeFoodDataCentralRepository(
        private val answer: () -> List<FoodDataCentralProduct>
    ) : FoodDataCentralRepository {
        val queries = mutableListOf<String>()

        override suspend fun searchUnbranded(
            query: String,
            apiKey: String?,
        ): List<FoodDataCentralProduct> {
            queries += query
            return answer()
        }

        override fun search(
            parameters: FoodDataCentralSearchParameters,
            pageSize: Int,
            remoteEnabled: Boolean,
            apiKey: String?,
            onNewProduct: suspend (Set<FoodDataCentralProduct>) -> Unit,
        ): Flow<PagingData<FoodDataCentralProduct>> = error("Not used")

        override fun count(parameters: FoodDataCentralSearchParameters): Flow<Int> =
            error("Not used")

        override fun observe(
            id: FoodDataCentralProductId,
            remoteEnabled: Boolean,
            apiKey: String?,
        ): Flow<RemoteData<FoodDataCentralProduct>> = error("Not used")

        override suspend fun refresh(
            id: FoodDataCentralProductId,
            apiKey: String?,
        ): Result<FoodDataCentralProduct, FoodDataCentralApiError> = error("Not used")
    }

    private class FixedSettings(private val settings: FoodDataCentralSettings) :
        FoodDataCentralSettingsRepository {
        override fun observe() = flowOf(settings)

        override suspend fun save(settings: FoodDataCentralSettings) = error("Not used")

        override suspend fun update(
            transform: (FoodDataCentralSettings) -> FoodDataCentralSettings
        ) = error("Not used")
    }

    private object NoCrypto : SoftwareCrypto {
        override fun encrypt(data: ByteArray) = error("Not used")

        override fun decrypt(data: ByteArray) = error("Not used")
    }
}
