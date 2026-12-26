package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class StashCardUiStateTest {
    private val home = Stash(StashId(), "Home")
    private val work = Stash(StashId(), "Work")

    @Test
    fun stashCardUiState_noStash_isNull() {
        assertNull(stashCardUiState(stashes = emptyList(), batches = emptyList()))
    }

    @Test
    fun stashCardUiState_stashWithoutFood_hasNoBatches() {
        assertEquals(
            StashCardUiState(stashes = listOf(home), recentBatches = emptyList()),
            stashCardUiState(stashes = listOf(home), batches = emptyList()),
        )
    }

    @Test
    fun stashCardUiState_fourBatches_showsNewestThreeFirst() {
        val batches = (1..4).map { batch(home, day = it) }

        assertEquals(
            listOf(batches[3], batches[2], batches[1]),
            stashCardUiState(listOf(home), batches)?.recentBatches?.map { it.batch },
        )
    }

    @Test
    fun stashCardUiState_oneStash_doesNotNameItOnBatches() {
        val state = stashCardUiState(listOf(home), listOf(batch(home, day = 1)))

        assertEquals(listOf(null), state?.recentBatches?.map { it.stashName })
    }

    @Test
    fun stashCardUiState_twoStashes_namesTheStashOfEachBatch() {
        val batches = listOf(batch(home, day = 1), batch(work, day = 2))

        assertEquals(
            listOf("Work", "Home"),
            stashCardUiState(listOf(home, work), batches)?.recentBatches?.map { it.stashName },
        )
    }

    private fun batch(stash: Stash, day: Int) =
        Batch(
            id = BatchId(),
            stashId = stash.id,
            snapshot =
                MeasuredFoodSnapshot(
                    snapshot =
                        TrackedLeafFoodSnapshot(
                            id = FoodSnapshotId.OpenFoodFacts("$day"),
                            name = FoodName(fallback = "Food $day"),
                            brand = null,
                            image = null,
                            nutritionFacts = NutritionFacts(),
                        ),
                    quantity = FoodSnapshotQuantity.Weight(100.grams, null, null),
                ),
            addedAt = Instant.parse("2026-01-0${day}T12:00:00Z"),
        )
}
