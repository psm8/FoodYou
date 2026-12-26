package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralEvent
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProductUpdatedEvent
import com.maksimowiczm.foodyou.fooddatacentral.domain.toSnapshot

/** Makes batches follow refreshed FoodData Central products. */
class StashFoodDataCentralSynchronizer(private val stashService: StashService) :
    EventHandler<FoodDataCentralEvent> {
    override suspend fun handle(event: FoodDataCentralEvent) {
        when (event) {
            is FoodDataCentralProductUpdatedEvent ->
                stashService.changeFood(
                    food = event.product.toSnapshot(),
                    servingQuantity = event.product.servingQuantity,
                    packageQuantity = event.product.packageQuantity,
                )
        }
    }
}
