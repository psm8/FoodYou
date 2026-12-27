package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashId

/**
 * A [food] to add as a batch.
 *
 * @property stashId null for the first stash.
 * @property takesIngredients whether its ingredients are taken out of the stashes.
 */
data class NewBatch(
    val id: BatchId,
    val food: MeasuredFoodSnapshot,
    val stashId: StashId?,
    val takesIngredients: Boolean,
)

/**
 * The [ids] of the batches that are really added, without those added before.
 *
 * @property usedInDishes what they take out of batches that were there already.
 */
data class AddedFoods(val ids: Set<BatchId>, val usedInDishes: Map<BatchId, Weight>)
