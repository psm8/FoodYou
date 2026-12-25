package com.maksimowiczm.foodyou.stash.infrastructure.room

import androidx.room3.*
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow

@Dao
interface BatchDao {
    @Transaction
    @Query("SELECT * FROM StashBatch WHERE isArchived = 0 ORDER BY addedAtEpochMs ASC, rowid ASC")
    fun observeOpen(): Flow<List<BatchWithTaken>>

    @Transaction
    @Query("SELECT * FROM StashBatch WHERE batchId = :batchId")
    suspend fun find(batchId: Uuid): BatchWithTaken?

    @Transaction
    @Query(
        """
        SELECT *
        FROM StashBatch
        WHERE batchId IN (
            SELECT batchId FROM StashBatchTaken WHERE diaryEntryId = :diaryEntryId
        )
        """
    )
    suspend fun findUsedBy(diaryEntryId: Uuid): List<BatchWithTaken>

    @Transaction
    suspend fun save(batch: BatchEntity, taken: List<BatchTakenEntity>) {
        upsertBatch(batch)
        upsertTaken(taken)
    }

    @Upsert suspend fun upsertBatch(batch: BatchEntity)

    @Upsert suspend fun upsertTaken(taken: List<BatchTakenEntity>)
}
