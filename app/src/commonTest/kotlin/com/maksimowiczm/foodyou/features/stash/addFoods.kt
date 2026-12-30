package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.stash.application.NewBatch
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashId
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.NewFood
import io.github.psm8.kcalibi.assumedeating.Purchase
import kotlin.time.Instant

/** Adds [snapshots] to one stash as food that takes no ingredients. */
internal suspend fun StashService.addFoods(
    snapshots: List<MeasuredFoodSnapshot>,
    stashId: StashId?,
    addedAt: Instant,
) =
    addFoods(
        snapshots.map { NewBatch(BatchId(), it, stashId, takesIngredients = false) },
        addedAt,
    )

/** Adds [purchases] to one stash. */
internal suspend fun AssumedEatingService.addFoods(
    purchases: List<Purchase>,
    stashId: StashId?,
    addedAt: Instant,
) = addFoods(purchases.map { NewFood(BatchId(), it, stashId) }, addedAt)
