package io.github.psm8.kcalibi.assumedeating

import io.github.psm8.kcalibi.stash.domain.BatchId
import io.github.psm8.kcalibi.stash.domain.StashId
import kotlin.time.Instant

/** Adds [purchases] to one stash. */
internal suspend fun AssumedEatingService.addFoods(
    purchases: List<Purchase>,
    stashId: StashId?,
    addedAt: Instant,
) = addFoods(purchases.map { NewFood(BatchId(), it, stashId) }, addedAt)
