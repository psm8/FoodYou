package com.maksimowiczm.foodyou.capabilities.foodtoadd

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantityUpdateService
import com.maksimowiczm.foodyou.common.domain.food.InitialQuantityCalculator
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipe
import com.maksimowiczm.foodyou.userrecipe.domain.toSnapshot
import io.github.psm8.kcalibi.assumedeating.ChosenPlan
import io.github.psm8.kcalibi.assumedeating.Purchase
import kotlinx.serialization.Serializable

/**
 * A food that was chosen but is not saved yet.
 *
 * @property readyWeight what a whole recipe weighs once cooked, null for any other food.
 * @property chosenPlan how long it lasts and which meals it suits, as far as the user chose.
 * @property lastChoice what the user was shown for the rest when setting the amount.
 */
@Serializable
data class FoodToAdd(
    val snapshot: MeasuredFoodSnapshot,
    val isLiquid: Boolean,
    // Adding food to a stash keeps this class in saved state, which can be older than these fields.
    val readyWeight: Weight? = null,
    val chosenPlan: ChosenPlan = ChosenPlan(),
    val lastChoice: ChosenPlan = ChosenPlan(),
)

internal fun FoodToAdd.toPurchase() = Purchase(snapshot, chosenPlan, lastChoice)

/**
 * Starts with one package when the size is known, because that is how food is bought. For a recipe
 * that is the whole recipe, because that is how it is cooked.
 */
internal fun foodToAdd(
    food: FoodSnapshot,
    servingQuantity: AbsoluteQuantity?,
    packageQuantity: AbsoluteQuantity?,
    isLiquid: Boolean,
): FoodToAdd {
    val quantity =
        if (packageQuantity != null) PackageQuantity(1.0)
        else InitialQuantityCalculator.calculate(servingQuantity, packageQuantity, isLiquid)

    return FoodToAdd(
        snapshot =
            MeasuredFoodSnapshot(
                snapshot = food,
                quantity =
                    FoodSnapshotQuantityUpdateService.map(
                        quantity = quantity,
                        servingQuantity = servingQuantity,
                        packageQuantity = packageQuantity,
                    ),
            ),
        isLiquid = isLiquid,
    )
}

internal fun UserRecipe.toFoodToAdd(): FoodToAdd =
    foodToAdd(
            food = toSnapshot(),
            servingQuantity = servingWeight.toAbsoluteQuantity(),
            packageQuantity = totalWeight.toAbsoluteQuantity(),
            isLiquid = false,
        )
        .copy(readyWeight = readyWeight)
