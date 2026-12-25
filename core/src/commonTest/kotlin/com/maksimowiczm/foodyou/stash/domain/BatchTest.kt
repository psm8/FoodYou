package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.amount
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.food.type
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.common.domain.ounces
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.bread
import com.maksimowiczm.foodyou.stash.packages
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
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

    @Test
    fun setTaken_partOfTheBatch_leavesTheRestInTheUnitItWasAddedIn() {
        fun leftOf(quantity: FoodSnapshotQuantity) =
            Batch(BatchId(), StashId(), bread(quantity), addedAt)
                .handle(BatchCommand.SetTaken(entryId, 100.grams))
                .amountLeft

        assertEquals(packages(1.8), leftOf(packages(2.0)))
        assertEquals(
            FoodSnapshotQuantity.Serving(3.0, 50.grams.toAbsoluteQuantity(), null),
            leftOf(FoodSnapshotQuantity.Serving(5.0, 50.grams.toAbsoluteQuantity(), null)),
        )
        assertEquals(
            FoodSnapshotQuantity.Volume(400.milliliters, null, null),
            leftOf(FoodSnapshotQuantity.Volume(500.milliliters, null, null)),
        )
        val ounces = leftOf(FoodSnapshotQuantity.Weight(10.ounces, null, null)).toQuantity()
        assertEquals(QuantityType.Ounce, ounces.type)
        assertEquals(10 - 100 / 28.3495, ounces.amount, absoluteTolerance = 1e-9)
    }

    @Test
    fun setTaken_sameAmountTwice_producesNoEvents() {
        val command = BatchCommand.SetTaken(entryId, 200.grams)

        assertEquals(emptyList(), breadBatch(500.0).handle(command).decide(command))
    }

    @Test
    fun setTaken_moreThanIsLeft_takesWhatIsLeftAndArchives() {
        val batch = breadBatch(200.0)

        val events = batch.decide(BatchCommand.SetTaken(entryId, 300.grams))

        assertEquals(
            listOf(
                BatchAmountTakenEvent(batch.id, entryId, 200.grams),
                BatchArchivedEvent(batch.id),
            ),
            events,
        )
    }

    @Test
    fun setTaken_archivedBatch_producesNoEvents() {
        val archived = breadBatch(200.0).handle(BatchCommand.SetTaken(entryId, 200.grams))

        assertEquals(emptyList(), archived.decide(BatchCommand.SetTaken(entryId, 100.grams)))
        assertEquals(
            emptyList(),
            archived.decide(BatchCommand.SetTaken(FoodDiaryEntryId(), 100.grams)),
        )
    }

    @Test
    fun setTaken_thirdsOfAPackage_archivesDespiteRounding() {
        val batch =
            Batch(BatchId(), StashId(), bread(packages(1.0)), addedAt)
                .handle(BatchCommand.SetTaken(FoodDiaryEntryId(), 166.6666.grams))
                .handle(BatchCommand.SetTaken(FoodDiaryEntryId(), 166.6666.grams))
                .handle(BatchCommand.SetTaken(FoodDiaryEntryId(), 166.6666.grams))

        assertTrue(batch.isArchived)
    }

    private val entryId = FoodDiaryEntryId()

    private fun breadBatch(grams: Double) = Batch(BatchId(), StashId(), bread(grams), addedAt)

    private fun Batch.handle(command: BatchCommand): Batch =
        assertNotNull(decide(command).fold(this as Batch?) { state, event -> state.apply(event) })
}
