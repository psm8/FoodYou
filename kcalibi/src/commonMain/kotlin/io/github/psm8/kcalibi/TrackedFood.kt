package io.github.psm8.kcalibi

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId

/** The food itself, also for an untracked copy of it. */
internal val FoodSnapshotId.tracked: FoodSnapshotId.Tracked?
    get() =
        when (this) {
            is FoodSnapshotId.Tracked -> this
            is FoodSnapshotId.Anonymous -> trackedId
        }
