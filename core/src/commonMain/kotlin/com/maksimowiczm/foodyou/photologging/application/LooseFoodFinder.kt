package com.maksimowiczm.foodyou.photologging.application

import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.map
import com.maksimowiczm.foodyou.fooddatacentral.application.FoodDataCentralService
import com.maksimowiczm.foodyou.photologging.domain.LooseFoodMatch
import com.maksimowiczm.foodyou.photologging.domain.matching
import com.maksimowiczm.foodyou.swissfoodcomposition.domain.SwissFoodCompositionRepository

/** Finds loose food in the built-in food database, or else in FoodData Central. */
class LooseFoodFinder(
    private val swissFoodCompositionRepository: SwissFoodCompositionRepository,
    private val foodDataCentralService: FoodDataCentralService,
) {
    /**
     * The matches for the English [name], best first. Empty when no database has the food, an error
     * when FoodData Central could not be searched.
     */
    suspend fun find(name: String): Result<List<LooseFoodMatch>, Exception> {
        val builtIn = findBuiltIn(name)
        return if (builtIn.isEmpty()) findInFoodDataCentral(name) else Ok(builtIn)
    }

    private suspend fun findBuiltIn(name: String): List<LooseFoodMatch> =
        swissFoodCompositionRepository
            .names()
            .map { (id, foodName) ->
                LooseFoodMatch(FoodSnapshotId.SwissFoodComposition(id.value), foodName)
            }
            .matching(name)

    private suspend fun findInFoodDataCentral(
        name: String
    ): Result<List<LooseFoodMatch>, Exception> =
        foodDataCentralService.searchUnbranded(name).map { products ->
            products
                .map {
                    LooseFoodMatch(
                        FoodSnapshotId.FoodDataCentral(it.id.fdcId),
                        FoodName(fallback = it.name),
                    )
                }
                .matching(name)
        }
}
