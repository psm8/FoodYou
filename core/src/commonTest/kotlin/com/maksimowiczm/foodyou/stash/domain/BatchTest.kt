package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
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
import com.maksimowiczm.foodyou.stash.servings
import com.maksimowiczm.foodyou.stash.weight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class BatchTest {
    private val addedAt = Instant.parse("2026-01-10T12:00:00Z")

    private fun add(count: Double) =
        BatchCommand.Add(
            id = BatchId(),
            stashId = StashId(),
            snapshot = bread(packages(count)),
            addedAt = addedAt,
        )

    @Test
    fun add_twoPackagesOf500g_leaves1000gShownAsTwoPackages() {
        val command = add(count = 2.0)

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
        val command = add(count = 2.0)
        val batch = null.decide(command).toBatch()

        assertEquals(emptyList(), batch.decide(command))
    }

    @Test
    fun add_zeroPackages_fails() {
        assertFailsWith<IllegalArgumentException> { null.decide(add(count = 0.0)) }
    }

    @Test
    fun setTaken_partOfTheBatch_leavesTheRestInTheUnitItWasAddedIn() {
        fun leftOf(quantity: FoodSnapshotQuantity) =
            Batch(BatchId(), StashId(), bread(quantity), addedAt).handle(take(100.0)).amountLeft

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
        val command = take(200.0)

        assertEquals(emptyList(), breadBatch(500.0).handle(command).decide(command))
    }

    @Test
    fun setTaken_moreThanIsLeft_takesWhatIsLeftAndArchives() {
        val batch = breadBatch(200.0)

        val events = batch.decide(take(300.0))

        assertEquals(
            listOf(
                BatchAmountTakenEvent(batch.id, entryId, 200.grams, addedAt),
                BatchArchivedEvent(batch.id),
            ),
            events,
        )
    }

    @Test
    fun setTaken_archivedBatch_producesNoEvents() {
        val archived = breadBatch(200.0).handle(take(200.0))

        assertEquals(emptyList(), archived.decide(take(100.0)))
    }

    @Test
    fun setTaken_thirdsOfAPackage_archivesDespiteRounding() {
        val batch =
            Batch(BatchId(), StashId(), bread(packages(1.0)), addedAt)
                .handle(take(166.6666, FoodDiaryEntryId()))
                .handle(take(166.6666, FoodDiaryEntryId()))
                .handle(take(166.6666, FoodDiaryEntryId()))

        assertEquals(BatchState.Archived, batch.state)
    }

    @Test
    fun correct_afterAnEntryTook_leavesTheTypedAmountAndFollowsLaterEdits() {
        val batch = breadBatch(500.0).handle(take(100.0))
        val lowered = batch.handle(correct(150.0))
        val raised = batch.handle(correct(700.0))

        assertEquals(weight(150.0), lowered.amountLeft)
        assertEquals(weight(210.0), lowered.handle(take(40.0)).amountLeft)
        assertEquals(weight(250.0), lowered.handle(take(0.0)).amountLeft)
        assertEquals(weight(700.0), raised.amountLeft)
        assertEquals(weight(800.0), raised.handle(take(0.0)).amountLeft)
    }

    @Test
    fun correct_twice_leavesTheLastAmount() {
        val batch = breadBatch(500.0).handle(correct(100.0)).handle(correct(300.0))

        assertEquals(weight(300.0), batch.amountLeft)
    }

    @Test
    fun correct_entryRaisedAfterwards_takesOnlyWhatIsReallyLeft() {
        val batch = breadBatch(500.0).handle(take(300.0)).handle(correct(20.0)).handle(take(400.0))

        assertEquals(320.grams, batch.taken.getValue(entryId).amount)
        assertEquals(BatchState.Archived, batch.state)
    }

    @Test
    fun correct_toZero_archivesTheBatchForGood() {
        val batch = breadBatch(300.0).handle(take(100.0))
        val command = correct(0.0)

        assertEquals(
            listOf(
                BatchAmountCorrectedEvent(batch.id, weight(0.0), StashCorrectionReason.ThrownAway),
                BatchArchivedEvent(batch.id),
            ),
            batch.decide(command),
        )
        assertEquals(emptyList(), batch.handle(command).decide(correct(100.0)))
    }

    @Test
    fun correct_raisedWithAReason_storesNoReason() {
        val batch = breadBatch(500.0)

        assertEquals(
            listOf<BatchEvent>(BatchAmountCorrectedEvent(batch.id, weight(700.0), reason = null)),
            batch.decide(correct(700.0)),
        )
    }

    @Test
    fun correct_amountAlreadyLeft_producesNoEvents() {
        val batch = breadBatch(500.0).handle(take(100.0))

        assertEquals(emptyList(), batch.decide(correct(400.0)))
        assertEquals(emptyList(), batch.handle(correct(150.0)).decide(correct(150.0)))
    }

    @Test
    fun goneWhenLeft_lowerAmount_isTheDifferenceInTheUnitOfTheBatch() {
        fun gone(added: FoodSnapshotQuantity, left: FoodSnapshotQuantity) =
            Batch(BatchId(), StashId(), bread(added), addedAt).goneWhenLeft(left)

        fun volume(milliliters: Int) =
            FoodSnapshotQuantity.Volume(milliliters.milliliters, null, null)

        assertEquals(bread(packages(1.5)), gone(packages(2.0), left = packages(0.5)))
        assertEquals(bread(servings(3.0)), gone(servings(3.0), left = servings(0.0)))
        assertEquals(bread(volume(400)), gone(volume(500), left = volume(100)))
        assertNull(gone(packages(2.0), left = packages(2.0)))
        assertNull(gone(packages(2.0), left = packages(3.0)))
    }

    @Test
    fun hasLessThan_ignoresRoundingAndComparesAcrossUnits() {
        val batch = Batch(BatchId(), StashId(), bread(packages(1.0 / 3)), addedAt)

        assertFalse(batch.hasLessThan(packages(1.0 / 3)))
        assertFalse(batch.hasLessThan(weight(166.6667)))
        assertTrue(batch.hasLessThan(weight(167.0)))
        assertTrue(batch.handle(take(100.0)).hasLessThan(weight(100.0)))
    }

    @Test
    fun move_afterAnEntryTook_changesOnlyTheStash() {
        val batch = breadBatch(500.0).handle(take(100.0))
        val workId = StashId()

        assertEquals(batch.copy(stashId = workId), batch.handle(BatchCommand.Move(workId)))
    }

    @Test
    fun move_toItsOwnStashOrWhenUsedUp_producesNoEvents() {
        val batch = breadBatch(200.0)
        val usedUp = batch.handle(take(200.0))

        assertEquals(emptyList(), batch.decide(BatchCommand.Move(batch.stashId)))
        assertEquals(emptyList(), usedUp.decide(BatchCommand.Move(StashId())))
    }

    @Test
    fun remove_openOrUsedUpBatch_closesItForGoodAndKeepsWhatEntriesTook() {
        val open = breadBatch(500.0).handle(take(200.0))
        val usedUp = breadBatch(200.0).handle(take(200.0))

        listOf(open, usedUp).forEach {
            val removed = it.handle(BatchCommand.Remove)

            assertEquals(BatchState.Removed, removed.state)
            assertEquals(it.taken, removed.taken)
            assertEquals(emptyList(), removed.decide(take(100.0)))
            assertEquals(emptyList(), removed.decide(correct(100.0)))
            assertEquals(emptyList(), removed.decide(BatchCommand.Move(StashId())))
            assertEquals(emptyList(), removed.decide(BatchCommand.Remove))
        }
    }

    private fun correct(grams: Double) =
        BatchCommand.Correct(weight(grams), StashCorrectionReason.ThrownAway)

    private val entryId = FoodDiaryEntryId()

    private fun take(grams: Double, id: FoodDiaryEntryId = entryId) =
        BatchCommand.SetTaken(id, TakenFood(grams.grams, addedAt))

    private fun breadBatch(grams: Double) = Batch(BatchId(), StashId(), bread(grams), addedAt)

    private fun Batch.handle(command: BatchCommand): Batch =
        assertNotNull(decide(command).fold(this as Batch?) { state, event -> state.apply(event) })
}
