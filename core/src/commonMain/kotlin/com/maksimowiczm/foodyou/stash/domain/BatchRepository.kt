package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlinx.coroutines.flow.Flow

/** Read model of the batches in all stashes. */
interface BatchRepository {
    /** Observes the open batches, oldest first. */
    fun observeOpen(): Flow<List<Batch>>

    /** Finds the batches the diary entry has used, closed ones included. */
    suspend fun findUsedBy(diaryEntryId: FoodDiaryEntryId): List<Batch>

    /** Finds the batches in the stash, closed ones included. */
    suspend fun findIn(stashId: StashId): List<Batch>

    /** Finds the batches of the food and of its untracked copies, closed ones included. */
    suspend fun findOf(foodId: FoodSnapshotId.Tracked): List<Batch>

    suspend fun save(batch: Batch)
}
