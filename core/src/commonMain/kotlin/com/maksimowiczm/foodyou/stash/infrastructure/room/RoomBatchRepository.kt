package com.maksimowiczm.foodyou.stash.infrastructure.room

import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.StashId
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class RoomBatchRepository(private val dao: BatchDao) : BatchRepository {
    override fun observeAll(): Flow<List<Batch>> =
        dao.observeAll().map { batches ->
            batches.map {
                Batch(
                    id = BatchId(it.batchId),
                    stashId = StashId(it.stashId),
                    snapshot = it.snapshot,
                    addedAt = Instant.fromEpochMilliseconds(it.addedAtEpochMs),
                )
            }
        }

    override suspend fun save(batch: Batch) {
        dao.save(
            BatchEntity(
                batchId = batch.id.value,
                stashId = batch.stashId.value,
                snapshot = batch.snapshot,
                addedAtEpochMs = batch.addedAt.toEpochMilliseconds(),
            )
        )
    }
}
