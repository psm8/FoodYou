package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeCreatedEvent
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeDeletedEvent
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeEvent
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeUpdatedEvent
import com.maksimowiczm.foodyou.userrecipe.domain.toSnapshot

/** Makes batches follow edited recipes and removes those of deleted ones. */
class StashRecipeSynchronizer(private val stashService: StashService) :
    EventHandler<UserRecipeEvent> {
    override suspend fun handle(event: UserRecipeEvent) {
        when (event) {
            is UserRecipeCreatedEvent -> Unit

            is UserRecipeUpdatedEvent ->
                stashService.changeFood(
                    food = event.recipe.toSnapshot(),
                    servingQuantity = AbsoluteQuantity.Weight(event.recipe.servingWeight),
                    packageQuantity = AbsoluteQuantity.Weight(event.recipe.totalWeight),
                )

            is UserRecipeDeletedEvent ->
                stashService.removeFood(FoodSnapshotId.UserRecipe(event.userRecipeId.value))
        }
    }
}
