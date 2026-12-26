package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.stash.bread
import com.maksimowiczm.foodyou.stash.cheese
import com.maksimowiczm.foodyou.stash.inGrams
import com.maksimowiczm.foodyou.stash.packages
import com.maksimowiczm.foodyou.stash.profile
import com.maksimowiczm.foodyou.stash.recipe
import com.maksimowiczm.foodyou.stash.servings
import com.maksimowiczm.foodyou.stash.toast
import com.maksimowiczm.foodyou.stash.weight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class AllocationTest {
    private val monday = Instant.parse("2026-01-05T12:00:00Z")
    private val friday = Instant.parse("2026-01-09T12:00:00Z")

    private val home = Stash(StashId(), "Home")
    private val work = Stash(StashId(), "Work")

    @Test
    fun allocate_foodInTwoStashes_takesFromTheFirstInPriorityOrder() {
        val atHome = batch(bread(500.0), home)
        val atWork = batch(bread(500.0), work)

        val homeFirst = allocate(entry(bread(200.0)), listOf(home, work), listOf(atWork, atHome))
        val workFirst = allocate(entry(bread(200.0)), listOf(work, home), listOf(atWork, atHome))

        assertEquals(mapOf(atHome.id to inGrams(200.0)), homeFirst.taken)
        assertEquals(mapOf(atWork.id to inGrams(200.0)), workFirst.taken)
    }

    @Test
    fun allocate_firstStashHasOnlyOtherFood_takesFromTheNextStash() {
        val cheeseAtHome = batch(cheese(500.0), home)
        val atWork = batch(bread(500.0), work)

        val allocation =
            allocate(entry(bread(200.0)), listOf(home, work), listOf(cheeseAtHome, atWork))

        assertEquals(mapOf(atWork.id to inGrams(200.0)), allocation.taken)
    }

    @Test
    fun allocate_firstStashRunsOut_reportsTheRestAsMissing() {
        val atHome = batch(bread(100.0), home)
        val atWork = batch(bread(300.0), work)

        val allocation = allocate(entry(bread(200.0)), listOf(home, work), listOf(atHome, atWork))

        assertEquals(
            Allocation(mapOf(atHome.id to inGrams(100.0)), missing = 100.grams),
            allocation,
        )
    }

    @Test
    fun allocate_twoBatches_emptiesTheOlderFirst() {
        val newer = batch(bread(500.0), home, addedAt = friday)
        val older = batch(bread(100.0), home, addedAt = monday)

        val allocation = allocate(entry(bread(150.0)), listOf(home), listOf(newer, older))

        assertEquals(
            Allocation(
                mapOf(older.id to inGrams(100.0), newer.id to inGrams(50.0)),
                missing = 0.grams,
            ),
            allocation,
        )
    }

    @Test
    fun allocate_foodInNoStash_isNotMissing() {
        val allocation =
            allocate(entry(bread(200.0)), listOf(home), listOf(batch(cheese(500.0), home)))

        assertEquals(Allocation(emptyMap(), missing = 0.grams), allocation)
    }

    @Test
    fun allocate_batchAddedLaterOnTheSameLocalDay_isUsed() {
        // 00:30 and 23:30 on 6 January in Warsaw, two different days in UTC.
        val eatenAt = Instant.parse("2026-01-05T23:30:00Z")
        val batch = batch(bread(500.0), home, addedAt = Instant.parse("2026-01-06T22:30:00Z"))
        val entry = entry(bread(200.0), timestamp = eatenAt)

        val inWarsaw =
            allocate(
                entry,
                BatchScope.FromSource(StashSource.Automatic),
                listOf(home),
                listOf(batch),
                TimeZone.of("Europe/Warsaw"),
            )
        val inUtc =
            allocate(
                entry,
                BatchScope.FromSource(StashSource.Automatic),
                listOf(home),
                listOf(batch),
                TimeZone.UTC,
            )

        assertEquals(mapOf(batch.id to inGrams(200.0)), inWarsaw.taken)
        assertEquals(Allocation(emptyMap(), missing = 0.grams), inUtc)
    }

    @Test
    fun allocate_usedBatchInAnotherTimeZone_rechecksTheDateOnlyWhenTheEntryMoved() {
        // 12:00 and 22:00 on 6 January in Warsaw. In Tokyo the batch was added on 7 January.
        val eatenAt = Instant.parse("2026-01-06T11:00:00Z")
        val entry = entry(bread(200.0), timestamp = eatenAt)
        val batch =
            batch(bread(500.0), home, addedAt = Instant.parse("2026-01-06T21:00:00Z"))
                .copy(taken = mapOf(entry.id to TakenFood(inGrams(200.0), eatenAt)))
        fun inTokyo(edited: FoodDiaryEntry) =
            allocate(
                edited,
                BatchScope.OnlyUsed(emptySet()),
                listOf(home),
                listOf(batch),
                TimeZone.of("Asia/Tokyo"),
            )

        val lowered = inTokyo(entry.copy(snapshot = bread(100.0)))
        val moved = inTokyo(entry.copy(timestamp = eatenAt - 1.hours))

        assertEquals(mapOf(batch.id to inGrams(100.0)), lowered.taken)
        assertEquals(emptyMap(), moved.taken)
    }

    @Test
    fun allocate_millilitersFromGrams_countsOneMilliliterAsOneGram() {
        val batch = batch(bread(500.0), home)
        val drunk = bread(FoodSnapshotQuantity.Volume(200.milliliters, null, null))

        val allocation = allocate(entry(drunk), listOf(home), listOf(batch))

        assertEquals(mapOf(batch.id to inGrams(200.0)), allocation.taken)
    }

    @Test
    fun allocate_untrackedCopy_countsAsTheFoodItWasCopiedFrom() {
        val batch = batch(bread(500.0), home)

        val allocation = allocate(entry(bread(200.0).anonymize()), listOf(home), listOf(batch))

        assertEquals(mapOf(batch.id to inGrams(200.0)), allocation.taken)
    }

    @Test
    fun allocate_roundingErrorBeyondTheBatch_touchesNoOtherBatch() {
        val older = batch(bread(packages(1.0 / 3)), home, addedAt = monday)
        val newer = batch(bread(500.0), home, addedAt = friday)

        val allocation = allocate(entry(bread(166.6667)), listOf(home), listOf(older, newer))

        assertEquals(setOf(older.id), allocation.taken.keys)
        assertEquals(0.grams, allocation.missing)
    }

    @Test
    fun allocate_recipeWithOnlyBreadInTheStash_takesTheBreadAndMissesNothing() {
        val batch = batch(bread(500.0), home)

        val allocation = allocate(entry(toast(150.0)), listOf(home), listOf(batch))

        assertEquals(Allocation(mapOf(batch.id to inGrams(100.0)), missing = 0.grams), allocation)
    }

    @Test
    fun allocate_ingredientsInTwoStashes_takesEachFromTheFirstThatHasIt() {
        val breadAtHome = batch(bread(500.0), home)
        val cheeseAtWork = batch(cheese(500.0), work)
        val batches = listOf(breadAtHome, cheeseAtWork)

        val automatic = allocate(entry(toast(300.0)), listOf(home, work), batches)
        val fromWork =
            allocate(
                entry(toast(300.0)),
                BatchScope.FromSource(StashSource.FromStash(work.id)),
                listOf(home, work),
                batches,
                TimeZone.UTC,
            )

        assertEquals(
            mapOf(breadAtHome.id to inGrams(200.0), cheeseAtWork.id to inGrams(100.0)),
            automatic.taken,
        )
        assertEquals(mapOf(cheeseAtWork.id to inGrams(100.0)), fromWork.taken)
    }

    @Test
    fun allocate_dishInALowerStash_isTakenBeforeIngredients() {
        val breadAtHome = batch(bread(500.0), home)
        val dishAtWork = batch(toast(servings(3.0)), work)

        val allocation =
            allocate(
                entry(toast(servings(1.0))),
                listOf(home, work),
                listOf(breadAtHome, dishAtWork),
            )

        assertEquals(mapOf(dishAtWork.id to BatchAmount(servings = 1.0)), allocation.taken)
    }

    @Test
    fun allocate_dishHasLess_isNotCompletedFromIngredients() {
        val dish = batch(toast(200.0), home)
        val bread = batch(bread(500.0), home)

        val allocation = allocate(entry(toast(300.0)), listOf(home), listOf(dish, bread))

        assertEquals(Allocation(mapOf(dish.id to inGrams(200.0)), missing = 100.grams), allocation)
    }

    @Test
    fun allocate_dishCookedAfterTheMeal_takesIngredientsFromTheChosenStash() {
        val dish = batch(toast(900.0), home, addedAt = friday)
        val bread = batch(bread(500.0), home, addedAt = monday)

        val allocation =
            allocate(
                entry(toast(300.0), monday),
                BatchScope.FromSource(StashSource.FromStash(home.id)),
                listOf(home),
                listOf(dish, bread),
                TimeZone.UTC,
            )

        assertEquals(mapOf(bread.id to inGrams(200.0)), allocation.taken)
    }

    @Test
    fun allocate_firstStashBoughtTheFoodAfterTheMeal_takesFromTheNextStash() {
        val atHome = batch(bread(500.0), home, addedAt = friday)
        val atWork = batch(bread(500.0), work, addedAt = monday)

        val allocation =
            allocate(entry(bread(200.0), monday), listOf(home, work), listOf(atHome, atWork))

        assertEquals(mapOf(atWork.id to inGrams(200.0)), allocation.taken)
    }

    @Test
    fun allocate_nestedDish_replacesOnlyItsOwnIngredients() {
        // 300 g of toast in the plate would be 200 g of bread, next to 100 g of plain bread.
        val nested = batch(toast(500.0), home)
        val bread = batch(bread(500.0), home)
        val cheese = batch(cheese(500.0), home)
        val plate = recipe("Plate", weight(400.0), toast(servings(1.0)), bread(100.0))

        val allocation = allocate(entry(plate), listOf(home), listOf(nested, bread, cheese))

        assertEquals(
            mapOf(nested.id to inGrams(300.0), bread.id to inGrams(100.0)),
            allocation.taken,
        )
    }

    @Test
    fun allocate_nestedDishInPackages_isTakenByWeight() {
        val nested = batch(toast(1000.0), home)
        val plate = recipe("Plate", weight(500.0), toast(packages(1.0)), cheese(500.0))

        val allocation = allocate(entry(plate), listOf(home), listOf(nested))

        assertEquals(mapOf(nested.id to inGrams(250.0)), allocation.taken)
    }

    @Test
    fun allocate_foodUsedDirectlyAndInANestedRecipe_isAddedUp() {
        val batch = batch(bread(250.0), home)
        val plate = recipe("Plate", weight(400.0), toast(300.0), bread(100.0))

        val allocation = allocate(entry(plate), listOf(home), listOf(batch))

        assertEquals(Allocation(mapOf(batch.id to inGrams(250.0)), missing = 50.grams), allocation)
    }

    @Test
    fun allocate_twiceTheRecipeWithALiquid_scalesEveryIngredient() {
        val milk =
            cheese(500.0).copy(quantity = FoodSnapshotQuantity.Volume(100.milliliters, null, null))
        val batch = batch(milk, home)
        val drink = recipe("Drink", weight(400.0), bread(100.0), milk)

        val allocation = allocate(entry(drink), listOf(home), listOf(batch))

        assertEquals(Allocation(mapOf(batch.id to inGrams(100.0)), missing = 100.grams), allocation)
    }

    @Test
    fun allocate_untrackedRecipe_takesTheFoodsItWasCopiedFrom() {
        val nested = batch(toast(500.0), home)
        val bread = batch(bread(500.0), home)
        val plate = recipe("Plate", weight(400.0), toast(300.0), bread(100.0)).anonymize()

        val allocation = allocate(entry(plate), listOf(home), listOf(nested, bread))

        assertEquals(
            mapOf(nested.id to inGrams(300.0), bread.id to inGrams(100.0)),
            allocation.taken,
        )
    }

    @Test
    fun allocate_recipeWithoutWeight_takesNothing() {
        val batch = batch(bread(500.0), home)
        val empty = recipe("Empty", weight(100.0), bread(0.0))

        val allocation = allocate(entry(empty), listOf(home), listOf(batch))

        assertEquals(Allocation(emptyMap(), missing = 0.grams), allocation)
    }

    @Test
    fun allocate_fromOneBatch_takesFromNoOtherEvenWhenItRunsOut() {
        val older = batch(bread(500.0), home, addedAt = monday)
        val picked = batch(bread(100.0), work, addedAt = friday)

        val allocation =
            allocate(
                entry(bread(150.0)),
                BatchScope.FromSource(StashSource.FromBatch(picked.id)),
                listOf(home, work),
                listOf(older, picked),
                TimeZone.UTC,
            )

        assertEquals(Allocation(mapOf(picked.id to inGrams(100.0)), missing = 50.grams), allocation)
    }

    private fun allocate(entry: FoodDiaryEntry, stashes: List<Stash>, batches: List<Batch>) =
        allocate(
            entry,
            BatchScope.FromSource(StashSource.Automatic),
            stashes,
            batches,
            TimeZone.UTC,
        )

    private fun entry(snapshot: MeasuredFoodSnapshot, timestamp: Instant = friday) =
        FoodDiaryEntry(FoodDiaryEntryId(), setOf(profile), snapshot, timestamp, mealId = null)

    private fun batch(snapshot: MeasuredFoodSnapshot, stash: Stash, addedAt: Instant = monday) =
        Batch(BatchId(), stash.id, snapshot, addedAt)
}
