@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantityUpdateService
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import kotlinx.datetime.TimeZone

/** Whether the same was eaten [before] and [after] an edit: the amount, the food and the day. */
internal fun isSameMeal(
    before: FoodDiaryEntry,
    after: FoodDiaryEntry,
    timeZone: TimeZone,
): Boolean =
    before.profileIds.size == after.profileIds.size &&
        before.timestamp.dateIn(timeZone) == after.timestamp.dateIn(timeZone) &&
        isSameFood(before.snapshot, after.snapshot)

/** The same amount of the same food, which may only have other details, sizes or ingredients. */
private fun isSameFood(before: MeasuredFoodSnapshot, after: MeasuredFoodSnapshot): Boolean {
    // Turning sync on is an edit: the entry then holds the food as it is now.
    val isSyncedAgain =
        before.id is FoodSnapshotId.Anonymous && after.id !is FoodSnapshotId.Anonymous
    if (isSyncedAgain || before.id.food != after.id.food) return false

    val resized =
        FoodSnapshotQuantityUpdateService.update(
            current = before.quantity,
            servingQuantity = after.quantity.servingQuantity,
            packageQuantity = after.quantity.packageQuantity,
        )
    return after.quantity == resized
}

internal fun Batch.changeFood(command: BatchCommand.ChangeFood): List<BatchEvent> {
    val quantity =
        FoodSnapshotQuantityUpdateService.update(
            current = snapshot.quantity,
            servingQuantity = command.servingQuantity.takeUnless { it.isZero },
            packageQuantity = command.packageQuantity.takeUnless { it.isZero },
        )
    val changed = MeasuredFoodSnapshot(command.food, quantity)
    return if (changed == snapshot) emptyList() else listOf(BatchFoodChangedEvent(id, changed))
}

private val AbsoluteQuantity?.isZero: Boolean
    get() = this != null && forceWeight() <= 0.grams
