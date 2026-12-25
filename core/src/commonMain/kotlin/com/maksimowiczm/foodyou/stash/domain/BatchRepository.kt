package com.maksimowiczm.foodyou.stash.domain

import kotlinx.coroutines.flow.Flow

/** Read model of the batches in all stashes. */
interface BatchRepository {
    /** Observes all batches, oldest first. */
    fun observeAll(): Flow<List<Batch>>

    suspend fun save(batch: Batch)
}
