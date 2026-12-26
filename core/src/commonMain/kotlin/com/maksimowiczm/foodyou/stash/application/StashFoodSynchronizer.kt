package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.TrackedFoodSnapshot
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProductUpdatedEvent
import com.maksimowiczm.foodyou.fooddatacentral.domain.toSnapshot
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProductUpdatedEvent
import com.maksimowiczm.foodyou.openfoodfacts.domain.toSnapshot
import com.maksimowiczm.foodyou.userproduct.domain.UserProductDeletedEvent
import com.maksimowiczm.foodyou.userproduct.domain.UserProductUpdatedEvent
import com.maksimowiczm.foodyou.userproduct.domain.toSnapshot
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeDeletedEvent
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeUpdatedEvent
import com.maksimowiczm.foodyou.userrecipe.domain.toSnapshot
import kotlinx.coroutines.flow.first

/** Makes batches follow edited foods and removes those of deleted ones. */
class StashFoodSynchronizer(
    private val stashService: StashService,
    private val foodDiaryService: FoodDiaryService,
) : EventHandler<DomainEvent> {
    override suspend fun handle(event: DomainEvent) {
        when (event) {
            is UserProductUpdatedEvent ->
                changeFood(
                    event.product.toSnapshot(),
                    event.product.servingQuantity,
                    event.product.packageQuantity,
                )

            is OpenFoodFactsProductUpdatedEvent ->
                changeFood(
                    event.product.toSnapshot(),
                    event.product.servingQuantity,
                    event.product.packageQuantity,
                )

            is FoodDataCentralProductUpdatedEvent ->
                changeFood(
                    event.product.toSnapshot(),
                    event.product.servingQuantity,
                    event.product.packageQuantity,
                )

            is UserRecipeUpdatedEvent ->
                changeFood(
                    event.recipe.toSnapshot(),
                    AbsoluteQuantity.Weight(event.recipe.servingWeight),
                    AbsoluteQuantity.Weight(event.recipe.totalWeight),
                )

            is UserProductDeletedEvent ->
                stashService.removeFood(FoodSnapshotId.UserProduct(event.userProductId.value))

            is UserRecipeDeletedEvent ->
                stashService.removeFood(FoodSnapshotId.UserRecipe(event.userRecipeId.value))

            else -> Unit
        }
    }

    private suspend fun changeFood(
        food: TrackedFoodSnapshot,
        servingQuantity: AbsoluteQuantity?,
        packageQuantity: AbsoluteQuantity?,
    ) =
        stashService.changeFood(food, servingQuantity, packageQuantity) {
            foodDiaryService.observe(it).first()
        }
}
