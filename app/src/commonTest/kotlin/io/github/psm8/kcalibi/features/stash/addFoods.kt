package io.github.psm8.kcalibi.features.stash

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.NewFood
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.stash.application.NewBatch
import io.github.psm8.kcalibi.stash.application.StashService
import io.github.psm8.kcalibi.stash.domain.BatchId
import io.github.psm8.kcalibi.stash.domain.StashId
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
