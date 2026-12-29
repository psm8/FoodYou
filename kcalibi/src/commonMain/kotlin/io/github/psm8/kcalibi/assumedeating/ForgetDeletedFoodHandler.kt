package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.userproduct.domain.UserProductDeletedEvent
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeDeletedEvent

/** Forgets the chosen plan of a deleted product or recipe. Other foods cannot be deleted. */
class ForgetDeletedFoodHandler(private val assumedEatingService: AssumedEatingService) :
    EventHandler<DomainEvent> {
    override suspend fun handle(event: DomainEvent) {
        val food =
            when (event) {
                is UserProductDeletedEvent -> FoodSnapshotId.UserProduct(event.userProductId.value)
                is UserRecipeDeletedEvent -> FoodSnapshotId.UserRecipe(event.userRecipeId.value)
                else -> return
            }
        assumedEatingService.forgetFood(food)
    }
}
