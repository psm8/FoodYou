package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProductUpdatedEvent
import com.maksimowiczm.foodyou.openfoodfacts.domain.toSnapshot

/** Makes batches follow refreshed Open Food Facts products. */
class StashOpenFoodFactsSynchronizer(private val stashService: StashService) :
    EventHandler<OpenFoodFactsProductUpdatedEvent> {
    override suspend fun handle(event: OpenFoodFactsProductUpdatedEvent) {
        stashService.changeFood(
            food = event.product.toSnapshot(),
            servingQuantity = event.product.servingQuantity,
            packageQuantity = event.product.packageQuantity,
        )
    }
}
