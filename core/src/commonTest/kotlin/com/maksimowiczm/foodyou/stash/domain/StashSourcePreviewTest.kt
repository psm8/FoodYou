package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.bread
import com.maksimowiczm.foodyou.stash.cheese
import com.maksimowiczm.foodyou.stash.domain.StashSource.Automatic
import com.maksimowiczm.foodyou.stash.domain.StashSource.FromBatch
import com.maksimowiczm.foodyou.stash.domain.StashSource.FromStash
import com.maksimowiczm.foodyou.stash.domain.StashSource.NotFromStash
import com.maksimowiczm.foodyou.stash.inGrams
import com.maksimowiczm.foodyou.stash.packages
import com.maksimowiczm.foodyou.stash.profile
import com.maksimowiczm.foodyou.stash.toast
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class StashSourcePreviewTest {
    private val monday = Instant.parse("2026-01-05T12:00:00Z")
    private val friday = Instant.parse("2026-01-09T12:00:00Z")

    private val home = Stash(StashId(), "Home")
    private val work = Stash(StashId(), "Work")
    private val fromHome = FromStash(home.id)
    private val fromWork = FromStash(work.id)

    @Test
    fun preview_foodInNoStash_offersNoStash() {
        val stashes = stashes(batch(cheese(500.0), home), batch(bread(500.0), home, friday))

        val preview = stashes.previewNew(entry(200.0, timestamp = monday))

        assertEquals(emptyList(), preview.stashes)
        assertFalse(preview.isShort)
        assertEquals(emptyList(), preview.notReturned)
    }

    @Test
    fun preview_newEntry_selectsTheStashItWillBeTakenFrom() {
        val stashes =
            stashes(
                batch(cheese(500.0), home),
                batch(bread(500.0), work),
            )

        val preview = stashes.previewNew(entry(200.0))

        assertEquals(listOf(work), preview.stashes)
        assertEquals(fromWork, preview.selected)
    }

    @Test
    fun preview_stashHasLess_isShortOnlyForThatStash() {
        val stashes = stashes(batch(bread(100.0), home), batch(bread(500.0), work))

        assertTrue(stashes.previewNew(entry(200.0)).isShort)
        assertFalse(stashes.previewNew(entry(200.0), fromWork).isShort)
        assertFalse(stashes.previewNew(entry(200.0), NotFromStash).isShort)
    }

    @Test
    fun preview_savedEntryRaisedBeyondItsBatch_isShortDespiteANewerBatch() {
        val entry = entry(200.0)
        val stashes =
            stashes(batch(bread(300.0), home).takenBy(entry, 200.0), batch(bread(500.0), home))

        assertFalse(
            stashes.previewSaved(entry, edited = entry.copy(snapshot = bread(300.0))).isShort
        )
        assertTrue(
            stashes.previewSaved(entry, edited = entry.copy(snapshot = bread(400.0))).isShort
        )
    }

    @Test
    fun preview_batchMovedAfterItWasUsed_selectsItsPresentStash() {
        val entry = entry(200.0)
        val atHome = batch(bread(500.0), home)
        val moved = batch(bread(300.0), home).takenBy(entry, 200.0).copy(stashId = work.id)

        val preview = stashes(atHome, moved).previewSaved(entry)

        assertEquals(fromWork, preview.selected)
        assertEquals(listOf(home, work), preview.stashes)
    }

    @Test
    fun preview_releasedBatch_isNoLongerTheSource() {
        val entry = entry(200.0)
        val released = batch(bread(500.0), home).takenBy(entry, 0.0)

        val preview = stashes(released, released = setOf(released.id)).previewSaved(entry)

        assertEquals(NotFromStash, preview.selected)
        assertEquals(listOf(home), preview.stashes)
    }

    @Test
    fun preview_usedUpBatchAndEntryLowered_offersTheRestToAddAgain() {
        val entry = entry(200.0)
        val stashes =
            stashes(batch(bread(200.0), home).takenBy(entry, 200.0, state = BatchState.Archived))

        assertEquals(emptyList(), stashes.previewSaved(entry).notReturned)
        assertEquals(
            listOf(bread(100.0)),
            stashes.previewSaved(entry, edited = entry.copy(snapshot = bread(100.0))).notReturned,
        )
        assertEquals(
            listOf(bread(packages(0.2))),
            stashes
                .previewSaved(entry, edited = entry.copy(snapshot = bread(packages(0.2))))
                .notReturned,
        )
    }

    @Test
    fun preview_batchIsUsedUp_offersStashesOnlyWhenOneHasTheFood() {
        val entry = entry(200.0)
        val usedUp = batch(bread(200.0), home).takenBy(entry, 200.0, state = BatchState.Archived)

        assertEquals(emptyList(), stashes(usedUp).previewSaved(entry).stashes)

        val preview = stashes(usedUp, batch(bread(500.0), work)).previewSaved(entry)
        assertEquals(listOf(home, work), preview.stashes)
        assertEquals(fromHome, preview.selected)
    }

    @Test
    fun preview_untrackedEntryLowered_offersTheTrackedFood() {
        val entry = entry(200.0)
        val stashes =
            stashes(batch(bread(200.0), home).takenBy(entry, 200.0, state = BatchState.Archived))

        val preview =
            stashes.previewSaved(entry, edited = entry.copy(snapshot = bread(100.0).anonymize()))

        assertEquals(listOf(bread(100.0)), preview.notReturned)
    }

    @Test
    fun preview_sourceChangedAwayFromUsedUpBatch_offersEverythingItGave() {
        val entry = entry(200.0)
        val usedUp = batch(bread(200.0), home).takenBy(entry, 200.0, state = BatchState.Archived)
        val stashes = stashes(usedUp, batch(bread(500.0), work))

        assertEquals(listOf(bread(200.0)), stashes.previewSaved(entry, fromWork).notReturned)
        assertEquals(emptyList(), stashes.previewSaved(entry, fromHome).notReturned)
        assertEquals(
            emptyList(),
            stashes.copy(released = setOf(usedUp.id)).previewSaved(entry).notReturned,
        )
    }

    @Test
    fun preview_chosenStashBoughtAfterTheEntry_takesNothingAndSaysSo() {
        val stashes = stashes(batch(bread(500.0), home), batch(bread(500.0), work, friday))
        val yesterday = entry(200.0, timestamp = friday - 1.days)

        val preview = stashes.previewNew(yesterday, fromWork)

        assertEquals(listOf(home), preview.stashes)
        assertEquals(NotFromStash, preview.selected)
        assertEquals(NotFromStash, preview.toStore)
    }

    @Test
    fun preview_entryMovedBeforeItsBatch_takesNothingAndSaysSo() {
        val saved = entry(200.0)
        val atHome = batch(bread(500.0), home, friday).takenBy(saved, 200.0)
        val stashes = stashes(atHome, batch(bread(500.0), work, monday))

        val preview = stashes.previewSaved(saved, edited = saved.copy(timestamp = friday - 2.days))

        assertEquals(listOf(work), preview.stashes)
        assertEquals(NotFromStash, preview.selected)
        assertNull(preview.toStore)
    }

    @Test
    fun preview_noStashCanFeedTheEntry_storesNotFromStashOnlyWhenPicked() {
        val saved = entry(200.0)
        val stashes = stashes(batch(bread(500.0), home, friday).takenBy(saved, 200.0))
        val moved = saved.copy(timestamp = friday - 2.days)

        assertEquals(emptyList(), stashes.previewSaved(saved, edited = moved).stashes)
        assertNull(stashes.previewSaved(saved, edited = moved).toStore)
        assertEquals(NotFromStash, stashes.previewSaved(saved, NotFromStash, moved).toStore)
    }

    @Test
    fun preview_sourceUnchanged_storesNothing() {
        val saved = entry(200.0)
        val stashes = stashes(batch(bread(500.0), home).takenBy(saved, 200.0))

        assertNull(stashes.previewSaved(saved).toStore)
        assertNull(stashes.previewSaved(saved, fromHome).toStore)
        assertNull(stashes.previewNew(entry(200.0)).toStore)
        assertEquals(fromHome, stashes.previewNew(entry(200.0), fromHome).toStore)
    }

    @Test
    fun preview_usedUpBatchGaveMoreThanTheSavedEntry_offersOnlyWhatThisEditLowers() {
        val saved = entry(150.0)
        val stashes =
            stashes(batch(bread(200.0), home).takenBy(saved, 200.0, state = BatchState.Archived))

        assertEquals(emptyList(), stashes.previewSaved(saved).notReturned)
        assertEquals(
            listOf(bread(50.0)),
            stashes.previewSaved(saved, edited = saved.copy(snapshot = bread(100.0))).notReturned,
        )
    }

    @Test
    fun preview_packageSizeChangedSinceTheBatchWasUsedUp_offersOnlyThePackagesFreed() {
        val saved = entry(0.0).copy(snapshot = packagesOf(500, 1.0))
        val stashes =
            stashes(
                batch(packagesOf(500, 1.0), home).takenBy(saved, 500.0, state = BatchState.Archived)
            )
        fun notReturned(edited: MeasuredFoodSnapshot) =
            stashes.previewSaved(saved, edited = saved.copy(snapshot = edited)).notReturned

        assertEquals(emptyList(), notReturned(packagesOf(400, 1.0)))
        assertEquals(listOf(packagesOf(400, 0.5)), notReturned(packagesOf(400, 0.5)))
        assertEquals(listOf(packagesOf(800, 0.5)), notReturned(packagesOf(800, 0.5)))
    }

    @Test
    fun preview_ingredientsFromTwoStashes_showsBothUntilOneIsPicked() {
        val stashes = stashes(batch(bread(500.0), home), batch(cheese(500.0), work))
        val entry = toastEntry(300.0)

        val automatic = stashes.previewNew(entry)
        val picked = stashes.previewNew(entry, fromHome)

        assertEquals(listOf(home, work), automatic.withoutPick)
        assertNull(automatic.selected)
        assertNull(automatic.toStore)
        assertEquals(listOf(home, work), picked.withoutPick)
        assertEquals(fromHome, picked.selected)
        assertEquals(fromHome, picked.toStore)
    }

    @Test
    fun preview_savedRecipeFromTwoStashes_storesAPickOfOneOfThem() {
        val saved = toastEntry(300.0)
        val stashes =
            stashes(
                batch(bread(500.0), home).takenBy(saved, 200.0),
                batch(cheese(500.0), work).takenBy(saved, 100.0),
            )

        assertNull(stashes.previewSaved(saved).selected)
        assertNull(stashes.previewSaved(saved).toStore)
        assertEquals(fromHome, stashes.previewSaved(saved, fromHome).toStore)
    }

    @Test
    fun preview_recipe_offersEveryStashWithADishOrAnIngredient() {
        val stashes = stashes(batch(toast(900.0), work), batch(cheese(500.0), home))

        val preview = stashes.previewNew(toastEntry(300.0))

        assertEquals(listOf(home, work), preview.stashes)
        assertEquals(fromWork, preview.selected)
    }

    @Test
    fun preview_recipeLoweredAfterItsIngredientsWereUsedUp_offersEachOfThem() {
        val saved = toastEntry(300.0)
        val stashes =
            stashes(
                batch(bread(200.0), home).takenBy(saved, 200.0, state = BatchState.Archived),
                batch(cheese(100.0), work).takenBy(saved, 100.0, state = BatchState.Archived),
            )

        val lowered = stashes.previewSaved(saved, edited = saved.copy(snapshot = toast(150.0)))

        assertEquals(listOf(bread(100.0), cheese(50.0)), lowered.notReturned)
    }

    @Test
    fun preview_recipeTurnedAwayFromAUsedUpIngredient_offersAllOfIt() {
        val saved = toastEntry(300.0)
        val stashes =
            stashes(
                batch(bread(200.0), home).takenBy(saved, 200.0, state = BatchState.Archived),
                batch(toast(900.0), work),
            )

        assertEquals(listOf(bread(200.0)), stashes.previewSaved(saved, fromWork).notReturned)
    }

    @Test
    fun preview_savedRecipeFromOneOfTwoStashes_offersToTakeFromBothAgain() {
        val saved = toastEntry(300.0)
        val bread = batch(bread(500.0), home).takenBy(saved, 200.0)
        val cheese = batch(cheese(500.0), work).takenBy(saved, 0.0)
        val stashes = stashes(bread, cheese, released = setOf(cheese.id))

        assertEquals(listOf(home, work), stashes.previewSaved(saved).automatic)
        assertEquals(fromHome, stashes.previewSaved(saved).selected)
        assertEquals(Automatic, stashes.previewSaved(saved, Automatic).selected)
        assertEquals(Automatic, stashes.previewSaved(saved, Automatic).toStore)
    }

    @Test
    fun preview_automaticSourceAddsNothing_isNotOffered() {
        val saved = toastEntry(300.0)
        val fromBoth =
            stashes(
                batch(bread(500.0), home).takenBy(saved, 200.0),
                batch(cheese(500.0), work).takenBy(saved, 100.0),
            )
        val onlyHome = stashes(batch(bread(500.0), home))

        assertEquals(emptyList(), fromBoth.previewSaved(saved).automatic)
        assertNull(fromBoth.previewSaved(saved, Automatic).toStore)
        assertEquals(emptyList(), onlyHome.previewSaved(saved).automatic)
        assertEquals(fromHome, onlyHome.previewSaved(saved, Automatic).toStore)
    }

    @Test
    fun preview_batchPicked_storesTheBatchAndNamesItsStash() {
        val atHome = batch(bread(500.0), home)
        val picked = batch(bread(500.0), work, addedAt = friday)

        val preview = stashes(atHome, picked).previewNew(entry(200.0), FromBatch(picked.id))

        assertEquals(FromBatch(picked.id), preview.toStore)
        assertEquals(fromWork, preview.selected)
    }

    @Test
    fun preview_pickedBatchCannotFeedTheEntry_takesFromNoStash() {
        val older = batch(bread(500.0), home)
        val tooNew = batch(bread(500.0), home, addedAt = friday)
        val otherFood = batch(cheese(500.0), home)
        val stashes = stashes(older, tooNew, otherFood)
        val entry = entry(200.0, timestamp = monday)

        listOf(tooNew, otherFood).forEach {
            val preview = stashes.previewNew(entry, FromBatch(it.id))
            assertEquals(NotFromStash, preview.toStore)
            assertEquals(NotFromStash, preview.selected)
        }
    }

    @Test
    fun preview_newDateRulesOutTheBatchThatGaveTheMost_namesTheStashThatStillFeedsTheEntry() {
        val saved = entry(200.0)
        val newerAtHome = batch(bread(500.0), home, friday).takenBy(saved, 150.0)
        val olderAtWork = batch(bread(500.0), work, monday).takenBy(saved, 50.0)
        val unusedAtHome = batch(bread(500.0), home, monday)
        val stashes = stashes(newerAtHome, olderAtWork, unusedAtHome)

        val preview = stashes.previewSaved(saved, edited = saved.copy(timestamp = friday - 2.days))

        assertEquals(fromWork, preview.selected)
        assertEquals(listOf(home, work), preview.stashes)
        assertNull(preview.toStore)
    }

    @Test
    fun preview_stashWasDeleted_isNotShownAndKeepingItStoresNothing() {
        val saved = entry(200.0)
        val removed = batch(bread(500.0), deletedStash).takenBy(saved, 200.0, BatchState.Removed)
        val stashes = stashes(removed, batch(bread(500.0), work))

        listOf(null, FromStash(deletedStash.id), FromBatch(removed.id)).forEach {
            val preview = stashes.previewSaved(saved, it)

            assertEquals(listOf(work), preview.stashes)
            assertEquals(NotFromStash, preview.selected)
            assertNull(preview.toStore)
        }
        assertEquals(fromWork, stashes.previewSaved(saved, fromWork).toStore)
    }

    @Test
    fun preview_removedBatchAndEntryLowered_offersNothingToAddAgain() {
        val saved = entry(200.0)
        val removed = batch(bread(200.0), deletedStash).takenBy(saved, 200.0, BatchState.Removed)
        val stashes = EntryStashes(emptyList(), listOf(removed), released = emptySet())

        val preview = stashes.previewSaved(saved, edited = saved.copy(snapshot = bread(100.0)))

        assertEquals(emptyList(), preview.notReturned)
        assertEquals(emptyList(), preview.stashes)
        assertFalse(preview.isShort)
    }

    @Test
    fun preview_savedEntryWhoseFoodOnlyGrew_isShortOnlyAfterAnEdit() {
        val saved = entry(0.0).copy(snapshot = packagesOf(700, 1.0))
        val stashes =
            stashes(
                batch(bread(600.0), home).takenBy(saved, 500.0),
                batch(bread(100.0), work),
            )

        assertFalse(stashes.previewSaved(saved).isShort)
        assertFalse(stashes.previewSaved(saved, fromHome).isShort)

        assertTrue(stashes.previewSaved(saved, fromWork).isShort)
        listOf(
                saved.copy(snapshot = packagesOf(700, 1.1)),
                saved.copy(timestamp = friday + 1.days),
            )
            .forEach { assertTrue(stashes.previewSaved(saved, edited = it).isShort) }
        val unsynced = saved.copy(snapshot = saved.snapshot.anonymize())
        assertTrue(stashes.previewSaved(unsynced, edited = saved).isShort)
    }

    @Test
    fun afterSaving_firstEntryUsesUpHome_nextOneIsTakenFromWork() {
        val stashes = stashes(batch(bread(100.0), home), batch(bread(500.0), work))
        assertEquals(fromHome, stashes.previewNew(entry(100.0)).selected)

        val left = stashes.afterSaving(entry(100.0), chosen = null, TimeZone.UTC)

        assertEquals(fromWork, left.previewNew(entry(100.0)).selected)
    }

    @Test
    fun afterSaving_firstEntryTakesFromTheChosenStash_nextOneIsShortOnlyThere() {
        val stashes = stashes(batch(bread(100.0), home), batch(bread(100.0), work))

        val left = stashes.afterSaving(entry(80.0), fromWork, TimeZone.UTC)

        assertTrue(left.previewNew(entry(30.0), fromWork).isShort)
        assertFalse(left.previewNew(entry(30.0), fromHome).isShort)
    }

    private fun packagesOf(grams: Int, count: Double) =
        bread(FoodSnapshotQuantity.Package(count, null, grams.grams.toAbsoluteQuantity()))

    private val deletedStash = Stash(StashId(), "Cellar")

    private fun toastEntry(grams: Double) = entry(0.0).copy(snapshot = toast(grams))

    private fun EntryStashes.previewNew(entry: FoodDiaryEntry, chosen: StashSource? = null) =
        preview(entry, saved = null, chosen, TimeZone.UTC)

    private fun EntryStashes.previewSaved(
        saved: FoodDiaryEntry,
        chosen: StashSource? = null,
        edited: FoodDiaryEntry = saved,
    ) = preview(edited, saved, chosen, TimeZone.UTC)

    private fun stashes(vararg batches: Batch, released: Set<BatchId> = emptySet()) =
        EntryStashes(listOf(home, work), batches.toList(), released)

    private fun entry(grams: Double, timestamp: Instant = friday) =
        FoodDiaryEntry(FoodDiaryEntryId(), setOf(profile), bread(grams), timestamp, mealId = null)

    private fun batch(snapshot: MeasuredFoodSnapshot, stash: Stash, addedAt: Instant = monday) =
        Batch(BatchId(), stash.id, snapshot, addedAt)

    private fun Batch.takenBy(
        entry: FoodDiaryEntry,
        grams: Double,
        state: BatchState = BatchState.Open,
    ) =
        copy(
            taken = mapOf(entry.id to TakenFood(inGrams(grams), entry.timestamp)),
            state = state,
        )
}
