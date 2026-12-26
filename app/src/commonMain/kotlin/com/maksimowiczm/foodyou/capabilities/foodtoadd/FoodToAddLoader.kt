package com.maksimowiczm.foodyou.capabilities.foodtoadd

import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.SearchDao
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.barcodeForms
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
import com.maksimowiczm.foodyou.userrecipe.application.UserRecipeService
import com.maksimowiczm.foodyou.userrecipe.domain.toSnapshot
import com.maksimowiczm.foodyou.userrecipe.domain.toUserRecipeId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/** The user's own product with this [barcode], or else the one in Open Food Facts. */
internal suspend fun scannedFoodId(
    barcode: String,
    findUserProduct: suspend (barcode: String) -> FoodSnapshotId.UserProduct?,
): FoodSnapshotId.Tracked =
    barcodeForms(barcode).firstNotNullOfOrNull { findUserProduct(it) }
        ?: FoodSnapshotId.OpenFoodFacts(barcode)

internal class FoodToAddLoader(
    private val userProductService: UserProductService,
    private val userRecipeService: UserRecipeService,
    private val openFoodFactsService: OpenFoodFactsService,
    private val foodDataCentralService: FoodDataCentralService,
    private val swissFoodCompositionRepository: SwissFoodCompositionRepository,
    private val searchDao: SearchDao,
) {
    suspend fun load(id: FoodSnapshotId.Tracked): RemoteData<FoodToAdd> =
        when (id) {
            is FoodSnapshotId.UserProduct ->
                RemoteData.fromNullable(
                    userProductService.observe(id.toUserProductId()).first()?.let {
                        foodToAdd(
                            it.toSnapshot(),
                            it.servingQuantity,
                            it.packageQuantity,
                            it.isLiquid,
                        )
                    }
                )

            is FoodSnapshotId.OpenFoodFacts ->
                openFoodFactsService.observe(OpenFoodFactsProductId(id.barcode)).loaded {
                    foodToAdd(it.toSnapshot(), it.servingQuantity, it.packageQuantity, false)
                }

            is FoodSnapshotId.FoodDataCentral ->
                foodDataCentralService.observe(FoodDataCentralProductId(id.fdcId)).loaded {
                    foodToAdd(it.toSnapshot(), it.servingQuantity, it.packageQuantity, false)
                }

            is FoodSnapshotId.SwissFoodComposition ->
                RemoteData.fromNullable(
                    swissFoodCompositionRepository
                        .observe(SwissFoodCompositionProductId(id.id))
                        .first()
                        ?.let { foodToAdd(it.toSnapshot(), null, null, false) }
                )

            is FoodSnapshotId.UserRecipe ->
                RemoteData.fromNullable(
                    userRecipeService.observe(id.toUserRecipeId()).first()?.let {
                        foodToAdd(
                                it.toSnapshot(),
                                AbsoluteQuantity.Weight(it.servingWeight),
                                AbsoluteQuantity.Weight(it.totalWeight),
                                false,
                            )
                            .copy(readyWeight = it.readyWeight)
                    }
                )
        }

    suspend fun findUserProduct(barcode: String): FoodSnapshotId.UserProduct? =
        searchDao.findProductIdByBarcode(barcode)?.let(FoodSnapshotId::UserProduct)

    private suspend fun <T> Flow<RemoteData<T>>.loaded(
        transform: (T) -> FoodToAdd
    ): RemoteData<FoodToAdd> {
        val loaded = first { it !is RemoteData.Loading }
        return when (val food = loaded.getOrNull()) {
            null if loaded is RemoteData.Error -> RemoteData.Error(loaded.error, null)
            null -> RemoteData.NotFound
            else -> RemoteData.Success(transform(food))
        }
    }
}
