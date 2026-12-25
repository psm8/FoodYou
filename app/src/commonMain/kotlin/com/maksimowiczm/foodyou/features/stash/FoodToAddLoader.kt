package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.SearchDao
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.getOrNull
import com.maksimowiczm.foodyou.fooddatacentral.application.FoodDataCentralService
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProductId
import com.maksimowiczm.foodyou.fooddatacentral.domain.toSnapshot
import com.maksimowiczm.foodyou.openfoodfacts.application.OpenFoodFactsService
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProductId
import com.maksimowiczm.foodyou.openfoodfacts.domain.toSnapshot
import com.maksimowiczm.foodyou.swissfoodcomposition.domain.SwissFoodCompositionProductId
import com.maksimowiczm.foodyou.swissfoodcomposition.domain.SwissFoodCompositionRepository
import com.maksimowiczm.foodyou.swissfoodcomposition.domain.toSnapshot
import com.maksimowiczm.foodyou.userproduct.application.UserProductService
import com.maksimowiczm.foodyou.userproduct.domain.toSnapshot
import com.maksimowiczm.foodyou.userproduct.domain.toUserProductId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

internal class FoodToAddLoader(
    private val userProductService: UserProductService,
    private val openFoodFactsService: OpenFoodFactsService,
    private val foodDataCentralService: FoodDataCentralService,
    private val swissFoodCompositionRepository: SwissFoodCompositionRepository,
    private val searchDao: SearchDao,
) {
    /** Null when the food cannot be loaded, and for recipes, which cannot be added yet. */
    suspend fun load(id: FoodSnapshotId.Tracked): FoodToAdd? =
        when (id) {
            is FoodSnapshotId.UserProduct ->
                userProductService.observe(id.toUserProductId()).first()?.let {
                    foodToAdd(it.toSnapshot(), it.servingQuantity, it.packageQuantity, it.isLiquid)
                }

            is FoodSnapshotId.OpenFoodFacts ->
                openFoodFactsService.observe(OpenFoodFactsProductId(id.barcode)).loaded()?.let {
                    foodToAdd(it.toSnapshot(), it.servingQuantity, it.packageQuantity, false)
                }

            is FoodSnapshotId.FoodDataCentral ->
                foodDataCentralService.observe(FoodDataCentralProductId(id.fdcId)).loaded()?.let {
                    foodToAdd(it.toSnapshot(), it.servingQuantity, it.packageQuantity, false)
                }

            is FoodSnapshotId.SwissFoodComposition ->
                swissFoodCompositionRepository
                    .observe(SwissFoodCompositionProductId(id.id))
                    .first()
                    ?.let { foodToAdd(it.toSnapshot(), null, null, false) }

            is FoodSnapshotId.UserRecipe -> null
        }

    suspend fun findUserProduct(barcode: String): FoodSnapshotId.UserProduct? =
        searchDao.findProductIdByBarcode(barcode)?.let(FoodSnapshotId::UserProduct)

    private suspend fun <T> Flow<RemoteData<T>>.loaded(): T? = first {
        it !is RemoteData.Loading
    }
        .getOrNull()
}
