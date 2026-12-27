package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.stash.domain.BatchCommand
import com.maksimowiczm.foodyou.stash.domain.BatchId

/**
 * The [batches] that are really added, without those added before.
 *
 * @property usedInDishes what the dishes among them take out of batches that were there already.
 */
data class AddedFoods(
    val batches: List<BatchCommand.Add>,
    val usedInDishes: Map<BatchId, Weight>,
)
