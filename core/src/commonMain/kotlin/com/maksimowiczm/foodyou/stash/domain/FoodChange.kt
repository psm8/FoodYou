@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantityUpdateService
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.grams

/**
 * Whether going from [before] to [after] says nothing new about what was eaten: the same amount of
 * the same food, which only has other details, sizes or ingredients.
 */
internal fun isOnlyFoodChange(before: MeasuredFoodSnapshot, after: MeasuredFoodSnapshot): Boolean =
    before.id.food == after.id.food &&
        after.quantity ==
            FoodSnapshotQuantityUpdateService.update(
                current = before.quantity,
                servingQuantity = after.quantity.servingQuantity,
                packageQuantity = after.quantity.packageQuantity,
            )

internal fun Batch.changeFood(command: BatchCommand.ChangeFood): List<BatchEvent> {
    val servingQuantity = command.servingQuantity.takeUnless { it.isZero }
    val packageQuantity = command.packageQuantity.takeUnless { it.isZero }
    val current = snapshot.quantity
    val changed =
        FoodSnapshotQuantityUpdateService.update(current, servingQuantity, packageQuantity)
    val changedSnapshot = MeasuredFoodSnapshot(command.food, changed)
    if (changedSnapshot == snapshot) return emptyList()

    // What was taken in packages keeps its weight when the package size is no longer known.
    val sizes =
        FoodSnapshotQuantityUpdateService.update(
            current = current,
            servingQuantity = servingQuantity ?: current.servingQuantity,
            packageQuantity = packageQuantity ?: current.packageQuantity,
        )
    val resizedTaken =
        if (!changed.isCounted) emptyList()
        else
            command.entries.mapNotNull { entry ->
                val uses = entry.usesOf(snapshot.id.food)
                val factor = uses.sizeRatioIn(sizes) / uses.sizeRatioIn(current)
                if (factor == 1.0) null else ResizedTakenFood(entry.id, factor)
            }
    return listOf(BatchFoodChangedEvent(id, changedSnapshot, resizedTaken))
}

private val AbsoluteQuantity?.isZero: Boolean
    get() = this != null && forceWeight() <= 0.grams

/** Whether the amount is a number of packages or servings. */
internal val FoodSnapshotQuantity.isCounted: Boolean
    get() = this is FoodSnapshotQuantity.Package || this is FoodSnapshotQuantity.Serving
