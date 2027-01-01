package io.github.psm8.kcalibi.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
import com.maksimowiczm.foodyou.common.domain.food.amount
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.food.type
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.common.domain.ounces
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import io.github.psm8.kcalibi.stash.bread
import io.github.psm8.kcalibi.stash.breadFood
import io.github.psm8.kcalibi.stash.inGrams
import io.github.psm8.kcalibi.stash.packages
import io.github.psm8.kcalibi.stash.servings
import io.github.psm8.kcalibi.stash.weight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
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
                BatchAmountTakenEvent(batch.id, entryId, inGrams(200.0), addedAt),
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

        assertEquals(inGrams(320.0), batch.taken.getValue(entryId).amount)
        assertEquals(BatchState.Archived, batch.state)
    }

    @Test
    fun correct_toZero_archivesTheBatchForGood() {
        val batch = breadBatch(300.0).handle(take(100.0))
        val command = correct(0.0)

        assertEquals(
            listOf(
                BatchAmountCorrectedEvent(batch.id, inGrams(0.0), StashCorrectionReason.ThrownAway),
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
            listOf<BatchEvent>(BatchAmountCorrectedEvent(batch.id, inGrams(700.0), reason = null)),
            batch.decide(correct(700.0)),
        )
    }

    @Test
    fun correct_loweredWithAnOldPackageSize_keepsTheReason() {
        val batch = breadBatch(packages(0.5)).handle(sizes(packageGrams = 400))

        assertEquals(
            listOf<BatchEvent>(
                BatchAmountCorrectedEvent(
                    batch.id,
                    BatchAmount(packages = 0.4),
                    StashCorrectionReason.ThrownAway,
                )
            ),
            batch.decide(correct(packages(0.4))),
        )
    }

    @Test
    fun correct_inPackagesTheBatchCannotCount_keepsTheirWeight() {
        val withoutSize = breadBatch(packages(2.0)).handle(sizes())

        listOf(breadBatch(1000.0), withoutSize).forEach { batch ->
            val events = batch.decide(correct(packages(0.5)))

            val corrected = assertIs<BatchAmountCorrectedEvent>(events.single())
            assertEquals(inGrams(250.0), corrected.amountLeft)
            assertEquals(weight(250.0), batch.handle(correct(packages(0.5))).amountLeft)
        }
    }

    @Test
    fun correct_amountAlreadyLeft_producesNoEvents() {
        val batch = breadBatch(500.0).handle(take(100.0))

        assertEquals(emptyList(), batch.decide(correct(400.0)))
        assertEquals(emptyList(), batch.handle(correct(150.0)).decide(correct(150.0)))
    }

    @Test
    fun changeFood_newPackageSize_changesPackagesAndNotGrams() {
        val batch =
            breadBatch(packages(2.0))
                .handle(take(BatchAmount(packages = 0.5)))
                .handle(take(BatchAmount(packages = 0.25, grams = 100.0), FoodDiaryEntryId()))

        val events = batch.decide(sizes(packageGrams = 400))

        val resized = FoodSnapshotQuantity.Package(2.0, null, 400.grams.toAbsoluteQuantity())
        assertEquals(listOf<BatchEvent>(BatchFoodChangedEvent(batch.id, bread(resized))), events)
        assertEquals(525.0, batch.gramsLeft)
        assertEquals(400.0, batch.handle(sizes(packageGrams = 400)).gramsLeft)
    }

    @Test
    fun changeFood_newServingSize_changesServingsAndNotPackages() {
        val batch =
            breadBatch(packagesWithServings)
                .handle(take(BatchAmount(servings = 3.0)))
                .handle(take(BatchAmount(packages = 0.5), FoodDiaryEntryId()))

        assertEquals(600.0, batch.gramsLeft)
        assertEquals(540.0, batch.handle(sizes(500, servingGrams = 70)).gramsLeft)
    }

    @Test
    fun changeFood_sizeRemoved_keepsTheWeightAndNoLongerCounts() {
        val batch =
            breadBatch(packagesWithServings)
                .handle(take(BatchAmount(packages = 0.5, servings = 1.0)))
                .handle(sizes(packageGrams = 400, servingGrams = 50))
        assertEquals(550.0, batch.gramsLeft)

        val withoutServings = batch.handle(sizes(packageGrams = 400))
        val withoutBoth = withoutServings.handle(sizes())

        assertEquals(1150.0, withoutServings.handle(sizes(packageGrams = 800)).gramsLeft)
        assertEquals(weight(550.0), withoutBoth.amountLeft)
        assertEquals(550.0, withoutBoth.handle(sizes(800, servingGrams = 70)).gramsLeft)
    }

    @Test
    fun changeFood_batchAddedByWeight_changesOnlyTheFood() {
        val batch = breadBatch(500.0).handle(take(100.0))
        val renamed = breadFood.copy(brand = "Bakery")

        val changed =
            batch.handle(BatchCommand.ChangeFood(renamed, null, 400.grams.toAbsoluteQuantity()))

        assertEquals(renamed, changed.snapshot.snapshot)
        assertEquals(400.0, changed.gramsLeft)
        assertEquals(batch.taken, changed.taken)
    }

    @Test
    fun changeFood_nothingChangedOrClosed_producesNoEvents() {
        val batch = breadBatch(packages(1.0))
        val usedUp = batch.handle(take(BatchAmount(packages = 1.0)))

        assertEquals(emptyList(), batch.decide(sizes(packageGrams = 500)))
        assertEquals(emptyList(), usedUp.decide(sizes(packageGrams = 400)))
    }

    @Test
    fun replaceFood_untouchedBatch_holdsTheNewFoodInItsAmount() {
        val batch = breadBatch(packages(2.0))

        val replaced = batch.handle(BatchCommand.ReplaceFood(rolls))

        assertEquals(rolls, replaced.snapshot)
        assertEquals(300.0, replaced.gramsLeft)
    }

    @Test
    fun replaceFood_amountCorrectedByHand_changesOnlyTheFood() {
        val batch = breadBatch(500.0).handle(correct(grams = 200.0))

        val replaced = batch.handle(BatchCommand.ReplaceFood(rolls))

        assertEquals(rolls.copy(quantity = weight(500.0)), replaced.snapshot)
        assertEquals(200.0, replaced.gramsLeft)
    }

    @Test
    fun replaceFood_sameFoodOrClosed_producesNoEvents() {
        val batch = breadBatch(500.0)
        val usedUp = batch.handle(take(500.0))

        assertEquals(emptyList(), batch.decide(BatchCommand.ReplaceFood(batch.snapshot)))
        assertEquals(emptyList(), usedUp.decide(BatchCommand.ReplaceFood(rolls)))
    }

    private val rolls = MeasuredFoodSnapshot(breadFood.copy(brand = "Rolls"), weight(300.0))

    @Test
    fun setTaken_mixCappedByWhatIsLeft_scalesPackagesAndGramsAlike() {
        val batch = breadBatch(packages(1.0))

        val taken = batch.handle(take(BatchAmount(packages = 1.0, grams = 500.0))).taken

        assertEquals(BatchAmount(packages = 0.5, grams = 250.0), taken.values.single().amount)
    }

    /** Two packages of 500 g with servings of 50 g. */
    private val packagesWithServings =
        FoodSnapshotQuantity.Package(
            2.0,
            50.grams.toAbsoluteQuantity(),
            500.grams.toAbsoluteQuantity(),
        )

    private fun sizes(packageGrams: Int? = null, servingGrams: Int? = null) =
        BatchCommand.ChangeFood(
            food = breadFood,
            servingQuantity = servingGrams?.grams?.toAbsoluteQuantity(),
            packageQuantity = packageGrams?.grams?.toAbsoluteQuantity(),
        )

    private val Batch.gramsLeft: Double
        get() = amountLeft.absoluteQuantity.forceWeight().grams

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

    private fun correct(grams: Double) = correct(weight(grams))

    private fun correct(amountLeft: FoodSnapshotQuantity) =
        BatchCommand.Correct(amountLeft, StashCorrectionReason.ThrownAway)

    private val entryId = FoodDiaryEntryId()

    private fun take(grams: Double, id: FoodDiaryEntryId = entryId) = take(inGrams(grams), id)

    private fun take(amount: BatchAmount, id: FoodDiaryEntryId = entryId) =
        BatchCommand.SetTaken(id, TakenFood(amount, addedAt))

    private fun breadBatch(grams: Double) = breadBatch(weight(grams))

    private fun breadBatch(quantity: FoodSnapshotQuantity) =
        Batch(BatchId(), StashId(), bread(quantity), addedAt)

    private fun Batch.handle(command: BatchCommand): Batch =
        assertNotNull(decide(command).fold(this as Batch?) { state, event -> state.apply(event) })
}
