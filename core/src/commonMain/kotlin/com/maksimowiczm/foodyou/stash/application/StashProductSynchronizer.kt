package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.userproduct.domain.UserProductCreatedEvent
import com.maksimowiczm.foodyou.userproduct.domain.UserProductDeletedEvent
import com.maksimowiczm.foodyou.userproduct.domain.UserProductEvent
import com.maksimowiczm.foodyou.userproduct.domain.UserProductImportedFoodYou3Event
import com.maksimowiczm.foodyou.userproduct.domain.UserProductUpdatedEvent
import com.maksimowiczm.foodyou.userproduct.domain.toSnapshot

/** Makes batches follow edited products and removes those of deleted ones. */
class StashProductSynchronizer(private val stashService: StashService) :
    EventHandler<UserProductEvent> {
    override suspend fun handle(event: UserProductEvent) {
        when (event) {
            is UserProductCreatedEvent -> Unit

            is UserProductImportedFoodYou3Event -> Unit

            is UserProductUpdatedEvent ->
                stashService.changeFood(
                    food = event.product.toSnapshot(),
                    servingQuantity = event.product.servingQuantity,
                    packageQuantity = event.product.packageQuantity,
                )

            is UserProductDeletedEvent ->
                stashService.removeFood(FoodSnapshotId.UserProduct(event.userProductId.value))
        }
    }
}
