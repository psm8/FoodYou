package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.bread
import com.maksimowiczm.foodyou.stash.cheese
import com.maksimowiczm.foodyou.stash.domain.StashSource.FromStash
import com.maksimowiczm.foodyou.stash.domain.StashSource.NotFromStash
import com.maksimowiczm.foodyou.stash.packages
import com.maksimowiczm.foodyou.stash.profile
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
        assertNull(preview.notReturned)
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
        val stashes = stashes(batch(bread(200.0), home).takenBy(entry, 200.0, isArchived = true))

        assertNull(stashes.previewSaved(entry).notReturned)
        assertEquals(
            bread(100.0),
            stashes.previewSaved(entry, edited = entry.copy(snapshot = bread(100.0))).notReturned,
        )
        assertEquals(
            bread(packages(0.2)),
            stashes
                .previewSaved(entry, edited = entry.copy(snapshot = bread(packages(0.2))))
                .notReturned,
        )
    }

    @Test
    fun preview_batchIsUsedUp_offersStashesOnlyWhenOneHasTheFood() {
        val entry = entry(200.0)
        val usedUp = batch(bread(200.0), home).takenBy(entry, 200.0, isArchived = true)

        assertEquals(emptyList(), stashes(usedUp).previewSaved(entry).stashes)

        val preview = stashes(usedUp, batch(bread(500.0), work)).previewSaved(entry)
        assertEquals(listOf(home, work), preview.stashes)
        assertEquals(fromHome, preview.selected)
    }

    @Test
    fun preview_untrackedEntryLowered_offersTheTrackedFood() {
        val entry = entry(200.0)
        val stashes = stashes(batch(bread(200.0), home).takenBy(entry, 200.0, isArchived = true))

        val preview =
            stashes.previewSaved(entry, edited = entry.copy(snapshot = bread(100.0).anonymize()))

        assertEquals(bread(100.0), preview.notReturned)
    }

    @Test
    fun preview_sourceChangedAwayFromUsedUpBatch_offersEverythingItGave() {
        val entry = entry(200.0)
        val usedUp = batch(bread(200.0), home).takenBy(entry, 200.0, isArchived = true)
        val stashes = stashes(usedUp, batch(bread(500.0), work))

        assertEquals(bread(200.0), stashes.previewSaved(entry, fromWork).notReturned)
        assertNull(stashes.previewSaved(entry, fromHome).notReturned)
        assertNull(stashes.copy(released = setOf(usedUp.id)).previewSaved(entry).notReturned)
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
        val stashes = stashes(batch(bread(200.0), home).takenBy(saved, 200.0, isArchived = true))

        assertNull(stashes.previewSaved(saved).notReturned)
        assertEquals(
            bread(50.0),
            stashes.previewSaved(saved, edited = saved.copy(snapshot = bread(100.0))).notReturned,
        )
    }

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

    private fun Batch.takenBy(entry: FoodDiaryEntry, grams: Double, isArchived: Boolean = false) =
        copy(
            taken = mapOf(entry.id to TakenFood(grams.grams, entry.timestamp)),
            isArchived = isArchived,
        )
}
