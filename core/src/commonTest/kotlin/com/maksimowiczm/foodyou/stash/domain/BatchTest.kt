package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.time.Instant

class BatchTest {
    private val addedAt = Instant.parse("2026-01-10T12:00:00Z")

    private fun add(packages: Double) =
        BatchCommand.Add(
            id = BatchId(),
            stashId = StashId(),
            snapshot =
                MeasuredFoodSnapshot(
                    snapshot =
                        TrackedLeafFoodSnapshot(
                            id = FoodSnapshotId.OpenFoodFacts("123"),
                            name = FoodName(fallback = "Bread"),
                            brand = null,
                            image = null,
                            nutritionFacts = NutritionFacts(),
                        ),
                    quantity =
                        FoodSnapshotQuantity.Package(
                            packages = packages,
                            servingQuantity = null,
                            packageQuantity = 500.grams.toAbsoluteQuantity(),
                        ),
                ),
            addedAt = addedAt,
        )

    @Test
    fun add_twoPackagesOf500g_leaves1000gShownAsTwoPackages() {
        val command = add(packages = 2.0)

        val events = null.decide(command)

        assertEquals(
            listOf<BatchEvent>(
                BatchAddedEvent(command.id, command.stashId, command.snapshot, addedAt)
            ),
            events,
        )
        val batch = assertNotNull(events.toBatch())
        assertEquals(1000.grams.toAbsoluteQuantity(), batch.amountLeft.absoluteQuantity)
        assertEquals(PackageQuantity(2.0), batch.amountLeft.toQuantity())
        assertEquals(addedAt, batch.addedAt)
    }

    @Test
    fun add_existingBatch_producesNoEvents() {
        val command = add(packages = 2.0)
        val batch = null.decide(command).toBatch()

        assertEquals(emptyList(), batch.decide(command))
    }

    @Test
    fun add_zeroPackages_fails() {
        assertFailsWith<IllegalArgumentException> { null.decide(add(packages = 0.0)) }
    }
}
