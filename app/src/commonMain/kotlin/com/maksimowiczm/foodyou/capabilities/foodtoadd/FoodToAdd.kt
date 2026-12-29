package com.maksimowiczm.foodyou.capabilities.foodtoadd

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantityUpdateService
import com.maksimowiczm.foodyou.common.domain.food.InitialQuantityCalculator
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipe
import com.maksimowiczm.foodyou.userrecipe.domain.toSnapshot
import io.github.psm8.kcalibi.assumedeating.ChosenPlan
import io.github.psm8.kcalibi.assumedeating.NewFood
import io.github.psm8.kcalibi.assumedeating.Purchase
import kotlinx.serialization.Serializable

/**
 * A food that was chosen but is not saved yet.
 *
 * @property readyWeight what a whole recipe weighs once cooked, null for any other food.
 * @property chosenPlan how long it lasts and which meals it suits, as far as the user chose.
 * @property lastChoice what the user was shown for the rest when setting the amount.
 * @property takesIngredients whether a dish takes its ingredients out of the stashes, null until
 *   its amount is set.
 * @property batchId the batch it becomes, null before it is put into a list. A list that is saved
 *   again has the same ones, so nothing is added twice.
 */
@Serializable
data class FoodToAdd(
    val snapshot: MeasuredFoodSnapshot,
    val isLiquid: Boolean,
    // Adding food to a stash keeps this class in saved state, which can be older than these fields.
    val readyWeight: Weight? = null,
    val chosenPlan: ChosenPlan = ChosenPlan(),
    val lastChoice: ChosenPlan = ChosenPlan(),
    val takesIngredients: Boolean? = null,
    val batchId: BatchId? = null,
)

internal fun FoodToAdd.toPurchase() =
    Purchase(snapshot, chosenPlan, lastChoice, takesIngredients == true)

/** Only for a food that was put into a list, because its batch has an ID since then. */
internal fun FoodToAdd.toNewFood(stashId: StashId?) =
    NewFood(checkNotNull(batchId), toPurchase(), stashId)

/** The foods whose ingredients are taken out of the stashes. */
internal fun List<FoodToAdd>.takingIngredients(): List<MeasuredFoodSnapshot> = map {
    it.toPurchase()
}
    .filter { it.takesIngredients }
    .map { it.food }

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
