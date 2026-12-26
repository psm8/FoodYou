package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlinx.coroutines.flow.Flow

/** Read model of the batches in all stashes. */
interface BatchRepository {
    /** Observes the batches that are not archived, oldest first. */
    fun observeOpen(): Flow<List<Batch>>

    /** Finds the batches the diary entry has used, archived ones included. */
    suspend fun findUsedBy(diaryEntryId: FoodDiaryEntryId): List<Batch>

    /** Finds the batches in the stash, archived ones included. */
    suspend fun findIn(stashId: StashId): List<Batch>

    suspend fun save(batch: Batch)
}
