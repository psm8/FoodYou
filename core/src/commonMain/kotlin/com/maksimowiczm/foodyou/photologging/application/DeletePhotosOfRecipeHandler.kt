package com.maksimowiczm.foodyou.photologging.application

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdate
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeDeletedEvent

/** Deletes the photos of a deleted recipe from the photo server. */
class DeletePhotosOfRecipeHandler(private val photoUpdates: PhotoUpdateService) :
    EventHandler<UserRecipeDeletedEvent> {
    override suspend fun handle(event: UserRecipeDeletedEvent) {
        val id = FoodSnapshotId.UserRecipe(event.userRecipeId.value)
        photoUpdates.add(listOf(PhotoUpdate.DeletePhotosOf(id)))
    }
}
