package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsEvent
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProductUpdatedEvent
import com.maksimowiczm.foodyou.openfoodfacts.domain.toSnapshot

/** Makes batches follow refreshed Open Food Facts products. */
class StashOpenFoodFactsSynchronizer(private val stashService: StashService) :
    EventHandler<OpenFoodFactsEvent> {
    override suspend fun handle(event: OpenFoodFactsEvent) {
        when (event) {
            is OpenFoodFactsProductUpdatedEvent ->
                stashService.changeFood(
                    food = event.product.toSnapshot(),
                    servingQuantity = event.product.servingQuantity,
                    packageQuantity = event.product.packageQuantity,
                )
        }
    }
}
