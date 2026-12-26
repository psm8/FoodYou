package com.maksimowiczm.foodyou.stash.infrastructure.room

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.TakenFood
import com.maksimowiczm.foodyou.stash.domain.food
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class RoomBatchRepository(private val dao: BatchDao) : BatchRepository {
    override fun observeOpen(): Flow<List<Batch>> =
        dao.observeOpen().map { batches -> batches.map { it.toBatch() } }

    override suspend fun findUsedBy(diaryEntryId: FoodDiaryEntryId): List<Batch> =
        dao.findUsedBy(diaryEntryId.id).map { it.toBatch() }

    override suspend fun findIn(stashId: StashId): List<Batch> =
        dao.findIn(stashId.value).map { it.toBatch() }

    override suspend fun findOf(foodId: FoodSnapshotId.Tracked): List<Batch> =
        dao.findOf(foodId).map { it.toBatch() }

    override suspend fun save(batch: Batch) {
        dao.save(
            batch =
                BatchEntity(
                    batchId = batch.id.value,
                    stashId = batch.stashId.value,
                    foodId = batch.snapshot.id.food as? FoodSnapshotId.Tracked,
                    snapshot = batch.snapshot,
                    addedAtEpochMs = batch.addedAt.toEpochMilliseconds(),
                    correctedGrams = batch.correctedGrams,
                    state = batch.state,
                ),
            taken =
                batch.taken.map { (diaryEntryId, food) ->
                    BatchTakenEntity(
                        batchId = batch.id.value,
                        diaryEntryId = diaryEntryId.id,
                        grams = food.amount.grams,
                        gramsBeforeCorrection =
                            batch.takenBeforeCorrection[diaryEntryId]?.grams ?: 0.0,
                        entryTimestamp = food.entryTimestamp.toString(),
                    )
                },
        )
    }

    private fun BatchWithTaken.toBatch() =
        Batch(
            id = BatchId(batch.batchId),
            stashId = StashId(batch.stashId),
            snapshot = batch.snapshot,
            addedAt = Instant.fromEpochMilliseconds(batch.addedAtEpochMs),
            taken =
                taken.associate {
                    FoodDiaryEntryId(it.diaryEntryId) to
                        TakenFood(it.grams.grams, Instant.parse(it.entryTimestamp))
                },
            correctedGrams = batch.correctedGrams,
            takenBeforeCorrection =
                taken.associate {
                    FoodDiaryEntryId(it.diaryEntryId) to it.gramsBeforeCorrection.grams
                },
            state = batch.state,
        )
}
