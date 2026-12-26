package com.maksimowiczm.foodyou.stash.infrastructure.room

import androidx.room3.*
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.stash.domain.BatchState
import kotlin.uuid.Uuid

@Entity(tableName = "StashBatch")
data class BatchEntity(
    @PrimaryKey val batchId: Uuid,
    val stashId: Uuid,
    /** Null for a food that was never tracked. */
    val foodId: FoodSnapshotId.Tracked?,
    val snapshot: MeasuredFoodSnapshot,
    val addedAtEpochMs: Long,
    val correctedGrams: Double,
    val state: BatchState,
)

@Entity(tableName = "StashBatchTaken", primaryKeys = ["batchId", "diaryEntryId"])
data class BatchTakenEntity(
    val batchId: Uuid,
    val diaryEntryId: Uuid,
    val grams: Double,
    val gramsBeforeCorrection: Double,
    /** ISO text, because it is compared with the timestamp of the entry and must stay exact. */
    val entryTimestamp: String,
)

data class BatchWithTaken(
    @Embedded val batch: BatchEntity,
    @Relation(parentColumns = ["batchId"], entityColumns = ["batchId"])
    val taken: List<BatchTakenEntity>,
)
