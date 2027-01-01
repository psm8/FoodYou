@file:MustUseReturnValues

package io.github.psm8.kcalibi.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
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
    val changed = snapshot.changedTo(command.food, command.servingQuantity, command.packageQuantity)
    return if (changed == snapshot) emptyList() else listOf(BatchFoodChangedEvent(id, changed))
}

internal fun Batch.replaceFood(food: MeasuredFoodSnapshot): List<BatchEvent> {
    val (snapshot, quantity) = food
    return when {
        isAmountCorrected ->
            changeFood(
                BatchCommand.ChangeFood(
                    snapshot,
                    quantity.servingQuantity,
                    quantity.packageQuantity,
                )
            )
        food == this.snapshot -> emptyList()
        else -> listOf(BatchFoodChangedEvent(id, food))
    }
}

/**
 * The same number of packages or servings of the edited [food]. It keeps its weight when it was
 * added by weight or the size is not known any more.
 */
internal fun MeasuredFoodSnapshot.changedTo(
    food: FoodSnapshot,
    servingQuantity: AbsoluteQuantity?,
    packageQuantity: AbsoluteQuantity?,
): MeasuredFoodSnapshot {
    val changed =
        FoodSnapshotQuantityUpdateService.update(
            current = quantity,
            servingQuantity = servingQuantity.takeUnless { it.isZero },
            packageQuantity = packageQuantity.takeUnless { it.isZero },
        )
    return MeasuredFoodSnapshot(food, changed)
}

private val AbsoluteQuantity?.isZero: Boolean
    get() = this != null && forceWeight() <= 0.grams
