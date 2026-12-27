package com.maksimowiczm.foodyou.photologging.application

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.fold
import com.maksimowiczm.foodyou.fooddatacentral.application.FoodDataCentralService
import com.maksimowiczm.foodyou.fooddatacentral.domain.toSnapshot
import com.maksimowiczm.foodyou.photologging.domain.LooseFood
import com.maksimowiczm.foodyou.photologging.domain.matching
import com.maksimowiczm.foodyou.swissfoodcomposition.domain.SwissFoodCompositionRepository

/** Finds loose food in the built-in food database, or else in FoodData Central. */
class LooseFoodFinder(
    private val swissFoodCompositionRepository: SwissFoodCompositionRepository,
    private val foodDataCentralService: FoodDataCentralService,
    private val logger: Logger,
) {
    /** The foods that match the English [name], best match first. None when a search fails. */
    suspend fun find(name: String): List<LooseFood> =
        findBuiltIn(name).ifEmpty { findInFoodDataCentral(name) }

    private suspend fun findBuiltIn(name: String): List<LooseFood> =
        swissFoodCompositionRepository
            .names()
            .map { (id, foodName) ->
                LooseFood(FoodSnapshotId.SwissFoodComposition(id.value), foodName)
            }
            .matching(name)

    private suspend fun findInFoodDataCentral(name: String): List<LooseFood> =
        foodDataCentralService
            .searchUnbranded(name)
            .fold(
                onSuccess = { products ->
                    products
                        .map { it.toSnapshot() }
                        .map { LooseFood(it.id, it.name) }
                        .matching(name)
                },
                onError = {
                    logger.e(it) { "Could not search FoodData Central for loose food" }
                    emptyList()
                },
            )
}
