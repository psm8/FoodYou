package com.maksimowiczm.foodyou.stash.infrastructure.room

import androidx.room3.*
import kotlinx.coroutines.flow.Flow

@Dao
interface BatchDao {
    @Query("SELECT * FROM StashBatch ORDER BY addedAtEpochMs ASC, rowid ASC")
    fun observeAll(): Flow<List<BatchEntity>>

    @Upsert suspend fun save(batch: BatchEntity)
}
