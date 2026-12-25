package com.maksimowiczm.foodyou.stash.infrastructure.room

import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.StashId
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class RoomBatchRepository(private val dao: BatchDao) : BatchRepository {
    override fun observeOpen(): Flow<List<Batch>> =
        dao.observeOpen().map { batches -> batches.map { it.toBatch() } }

    override suspend fun find(id: BatchId): Batch? = dao.find(id.value)?.toBatch()

    override suspend fun findUsedBy(diaryEntryId: FoodDiaryEntryId): List<Batch> =
        dao.findUsedBy(diaryEntryId.id).map { it.toBatch() }

    override suspend fun save(batch: Batch) {
        dao.save(
            batch =
                BatchEntity(
                    batchId = batch.id.value,
                    stashId = batch.stashId.value,
                    snapshot = batch.snapshot,
                    addedAtEpochMs = batch.addedAt.toEpochMilliseconds(),
                    isArchived = batch.isArchived,
                ),
            taken =
                batch.taken.map { (diaryEntryId, amount) ->
                    BatchTakenEntity(batch.id.value, diaryEntryId.id, amount.grams)
                },
        )
    }

    private fun BatchWithTaken.toBatch() =
        Batch(
            id = BatchId(batch.batchId),
            stashId = StashId(batch.stashId),
            snapshot = batch.snapshot,
            addedAt = Instant.fromEpochMilliseconds(batch.addedAtEpochMs),
            taken = taken.associate { FoodDiaryEntryId(it.diaryEntryId) to it.grams.grams },
            isArchived = batch.isArchived,
        )
}
