package com.maksimowiczm.foodyou.photologging.application

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdate
import com.maksimowiczm.foodyou.userproduct.domain.UserProductDeletedEvent

/** Deletes the photos of a deleted product from the photo server. */
class DeletePhotosOfProductHandler(private val photoUpdates: PhotoUpdateService) :
    EventHandler<UserProductDeletedEvent> {
    override suspend fun handle(event: UserProductDeletedEvent) {
        val id = FoodSnapshotId.UserProduct(event.userProductId.value)
        photoUpdates.add(listOf(PhotoUpdate.DeletePhotosOf(id)))
    }
}
