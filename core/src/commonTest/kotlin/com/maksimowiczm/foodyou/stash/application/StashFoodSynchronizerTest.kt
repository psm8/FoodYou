package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.DeleteStrategy
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProduct
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProductId
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralProductUpdatedEvent
import com.maksimowiczm.foodyou.fooddatacentral.domain.toSnapshot
import com.maksimowiczm.foodyou.fooddiary.application.FoodDataCentralFoodDiarySynchronizer
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryProductSynchronizer
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryRecipeSynchronizer
import com.maksimowiczm.foodyou.fooddiary.application.OpenFoodFactsFoodDiarySynchronizer
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProduct
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProductId
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProductUpdatedEvent
import com.maksimowiczm.foodyou.openfoodfacts.domain.toSnapshot
import com.maksimowiczm.foodyou.stash.StashFixture
import com.maksimowiczm.foodyou.stash.cheese
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchAmount
import com.maksimowiczm.foodyou.stash.domain.BatchState
import com.maksimowiczm.foodyou.stash.domain.StashCorrectionReason
import com.maksimowiczm.foodyou.stash.domain.StashSource
import com.maksimowiczm.foodyou.stash.friday
import com.maksimowiczm.foodyou.stash.monday
import com.maksimowiczm.foodyou.stash.runStashTest
import com.maksimowiczm.foodyou.stash.weight
import com.maksimowiczm.foodyou.userproduct.domain.UserProduct
import com.maksimowiczm.foodyou.userproduct.domain.UserProductDeletedEvent
import com.maksimowiczm.foodyou.userproduct.domain.UserProductEvent
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import com.maksimowiczm.foodyou.userproduct.domain.UserProductUpdatedEvent
import com.maksimowiczm.foodyou.userproduct.domain.toSnapshot
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipe
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeDeletedEvent
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeEvent
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeUpdatedEvent
import com.maksimowiczm.foodyou.userrecipe.domain.toSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent

/**
 * Food edits in, what is left in the stash out. With a diary entry, a test runs with both orders of
 * the events.
 */
class StashFoodSynchronizerTest {
    private enum class First {
        Diary,
        Stash,
    }

    private fun runInBothOrders(block: suspend StashFixture.(First) -> Unit) =
        First.entries.forEach { first -> runStashTest { block(first) } }

    private val loaf =
        UserProduct(
            id = UserProductId(),
            name = FoodName(fallback = "Loaf"),
            brand = null,
            barcode = null,
            note = null,
            image = null,
            nutritionFacts = NutritionFacts(),
            servingQuantity = 50.grams.toAbsoluteQuantity(),
            packageQuantity = 500.grams.toAbsoluteQuantity(),
            isLiquid = false,
        )

    private fun loafOf(grams: Int) = loaf.copy(packageQuantity = grams.grams.toAbsoluteQuantity())

    private fun UserProduct.packages(count: Double) =
        MeasuredFoodSnapshot(
            toSnapshot(),
            FoodSnapshotQuantity.Package(count, servingQuantity, checkNotNull(packageQuantity)),
        )

    private fun UserProduct.servings(count: Double) =
        MeasuredFoodSnapshot(
            toSnapshot(),
            FoodSnapshotQuantity.Serving(count, checkNotNull(servingQuantity), packageQuantity),
        )

    private fun UserProduct.weighing(grams: Double) =
        MeasuredFoodSnapshot(
            toSnapshot(),
            FoodSnapshotQuantity.Weight(grams.grams, servingQuantity, packageQuantity),
        )

    /** One serving, so a serving and the whole recipe are the same. */
    private fun recipe(vararg ingredients: MeasuredFoodSnapshot) =
        UserRecipe(recipeId, FoodName(fallback = "Toast"), null, null, 1.0, ingredients.toList())

    private val recipeId = UserRecipeId()

    private fun UserRecipe.servings(count: Double) =
        MeasuredFoodSnapshot(
            toSnapshot(),
            FoodSnapshotQuantity.Serving(
                count,
                AbsoluteQuantity.Weight(servingWeight),
                AbsoluteQuantity.Weight(totalWeight),
            ),
        )

    private fun UserRecipe.weighing(grams: Double) =
        servings(1.0)
            .copy(
                quantity =
                    FoodSnapshotQuantity.Weight(
                        grams.grams,
                        AbsoluteQuantity.Weight(servingWeight),
                        AbsoluteQuantity.Weight(totalWeight),
                    )
            )

    private suspend fun StashFixture.announce(event: DomainEvent, first: First) {
        val inDiary: suspend () -> Unit = {
            when (event) {
                is UserProductEvent -> FoodDiaryProductSynchronizer(diary).handle(event)
                is UserRecipeEvent -> FoodDiaryRecipeSynchronizer(diary).handle(event)
                is OpenFoodFactsProductUpdatedEvent ->
                    OpenFoodFactsFoodDiarySynchronizer(diary).handle(event)
                is FoodDataCentralProductUpdatedEvent ->
                    FoodDataCentralFoodDiarySynchronizer(diary).handle(event)
                else -> error("No synchronizer for $event")
            }
            test.runCurrent()
        }
        val inStash: suspend () -> Unit = {
            when (event) {
                is UserProductEvent -> StashProductSynchronizer(stash).handle(event)
                is UserRecipeEvent -> StashRecipeSynchronizer(stash).handle(event)
                is OpenFoodFactsProductUpdatedEvent ->
                    StashOpenFoodFactsSynchronizer(stash).handle(event)
                is FoodDataCentralProductUpdatedEvent ->
                    StashFoodDataCentralSynchronizer(stash).handle(event)
                else -> error("No synchronizer for $event")
            }
        }

        test.runCurrent()
        val both = listOf(inDiary, inStash)
        (if (first == First.Diary) both else both.reversed()).forEach { it() }
    }

    private suspend fun StashFixture.update(product: UserProduct, first: First) =
        announce(UserProductUpdatedEvent(product), first)

    private suspend fun StashFixture.gramsLeft(): List<Double> = batches().map { it.gramsLeft }

    private val Batch.gramsLeft: Double
        get() = amountLeft.absoluteQuantity.forceWeight().grams

    @Test
    fun resize_halfAPackageEaten_leavesHalfOfTheNewSize() = runInBothOrders { first ->
        listOf(true, false).forEach { isSynced ->
            add(loaf.packages(1.0))
            val food = loaf.packages(0.5)
            log(
                if (isSynced) food else food.anonymize(),
                source = StashSource.FromBatch(batches().last().id),
            )
        }

        update(loafOf(400), first)
        assertEquals(List(2) { loafOf(400).packages(0.5).quantity }, left())

        update(loafOf(800), first)
        assertEquals(listOf(400.0, 400.0), gramsLeft())
    }

    @Test
    fun resize_announcedTwice_changesNothingTheSecondTime() = runInBothOrders { first ->
        add(loaf.packages(1.0))
        log(loaf.packages(0.5))
        update(loafOf(400), first)
        val writes = eventStore.storedAtOnce.sum()

        update(loafOf(400), first)

        assertEquals(writes, eventStore.storedAtOnce.sum())
        assertEquals(listOf(200.0), gramsLeft())
    }

    @Test
    fun resize_entryIsEditedAfterwards_takesPackagesOfTheNewSize() = runInBothOrders { first ->
        add(loaf.packages(1.0))
        val synced = log(loaf.packages(0.5))
        add(loaf.packages(1.0))
        val unsynced =
            log(
                loaf.packages(0.5).anonymize(),
                source = StashSource.FromBatch(batches().last().id),
            )
        update(loafOf(400), first)

        edit(synced) { it.copy(snapshot = loafOf(400).packages(0.75)) }
        edit(unsynced) { it.copy(snapshot = loaf.packages(0.75).anonymize()) }
        assertEquals(listOf(100.0, 100.0), gramsLeft())

        edit(synced) { null }
        edit(unsynced) { null }
        assertEquals(listOf(400.0, 400.0), gramsLeft())
    }

    @Test
    fun resize_entrySpannedAUsedUpBatch_laterEditsCountItsPackageAsOne() =
        runInBothOrders { first ->
            add(loaf.packages(1.0))
            add(loaf.packages(1.0))
            val id = log(loaf.packages(1.5))

            update(loafOf(400), first)
            assertEquals(listOf(200.0), gramsLeft())

            edit(id) { it.copy(snapshot = loafOf(400).packages(1.25)) }
            assertEquals(listOf(300.0), gramsLeft())
        }

    @Test
    fun resize_batchAddedByWeight_staysUnchanged() = runInBothOrders { first ->
        val (_, unsynced) =
            listOf(true, false).map { isSynced ->
                add(loaf.weighing(300.0))
                val food = loaf.packages(0.5)
                log(
                    if (isSynced) food else food.anonymize(),
                    source = StashSource.FromBatch(batches().last().id),
                )
            }

        listOf(400, 800).forEach {
            update(loafOf(it), first)
            assertEquals(listOf(50.0, 50.0), gramsLeft())
        }

        // An edit takes the weight on the entry, which kept its own package size.
        edit(unsynced) { it.copy(snapshot = loaf.packages(0.25).anonymize()) }
        assertEquals(listOf(50.0, 175.0), gramsLeft())
    }

    @Test
    fun resize_usedUpBatch_addsNoFood() = runInBothOrders { first ->
        add(loaf.packages(1.0))
        val id = log(loaf.packages(1.0))
        add(cheese(100.0))

        update(loafOf(800), first)

        assertEquals(loafOf(800).packages(1.0), diary.observe(id).first()?.snapshot)
        assertEquals(listOf(weight(100.0)), left())
        assertEquals(BatchAmount(packages = 1.0), usedBy(id).taken.getValue(id).amount)
    }

    @Test
    fun resize_moreEatenThanTheNewSize_leavesNothingButArchivesNothing() =
        runInBothOrders { first ->
            add(loaf.packages(1.0))
            val byWeight = log(loaf.weighing(250.0))
            val byPackage = log(loaf.packages(0.4).anonymize())

            update(loafOf(300), first)
            assertEquals(emptyList(), left())

            // Used up for other entries, which find food elsewhere.
            add(loafOf(300).packages(1.0))
            log(loafOf(300).packages(0.5))
            assertEquals(listOf(150.0), gramsLeft())
            edit(byWeight) { it.copy(timestamp = monday) }
            assertEquals(BatchState.Open, usedBy(byPackage).state)

            update(loaf, first)
            assertEquals(listOf(50.0, 250.0), gramsLeft())
        }

    @Test
    fun resize_correctedToHalfAPackage_isHalfOfTheNewSize() = runInBothOrders { first ->
        add(loaf.packages(1.0))
        val byWeight = log(loaf.weighing(100.0))
        val byPackage = log(loaf.packages(0.1))
        val half = loaf.packages(0.5).quantity
        stash.correctAmount(batches().single().id, half, StashCorrectionReason.WrongCount)

        update(loafOf(400), first)
        assertEquals(listOf(200.0), gramsLeft())

        // Eaten after the correction, so it lowers what was left.
        log(loafOf(400).weighing(30.0))
        update(loaf, first)
        assertEquals(listOf(220.0), gramsLeft())

        edit(byWeight) { null }
        edit(byPackage) { null }
        assertEquals(listOf(370.0), gramsLeft())
    }

    @Test
    fun resize_entryDeletedAfterACorrection_countsTheReturnedPackages() = runInBothOrders { first ->
        val id = halfEatenAndCorrected()
        edit(id) { null }

        update(loafOf(400), first)

        assertEquals(320.0, gramsLeft().single(), absoluteTolerance = 1e-9)
    }

    @Test
    fun resize_entryChangedToGramsAfterACorrection_countsBothInTheirOwnUnit() =
        runInBothOrders { first ->
            val id = halfEatenAndCorrected()
            edit(id) { it.copy(snapshot = loaf.weighing(200.0)) }

            update(loafOf(400), first)

            assertEquals(120.0, gramsLeft().single(), absoluteTolerance = 1e-9)
        }

    /** 0.8 packages, of which the entry took 0.5. */
    private suspend fun StashFixture.halfEatenAndCorrected(): FoodDiaryEntryId {
        add(loaf.packages(1.0))
        val id = log(loaf.packages(0.5))
        val left = loaf.packages(0.3).quantity
        stash.correctAmount(batches().single().id, left, StashCorrectionReason.WrongCount)
        return id
    }

    @Test
    fun resize_ingredientSinceRemovedFromTheRecipe_countsThePackagesTaken() =
        runInBothOrders { first ->
            add(loaf.packages(1.0))
            log(recipe(loaf.packages(0.5), cheese(100.0)).servings(1.0))
            announce(UserRecipeUpdatedEvent(recipe(cheese(100.0))), first)

            update(loafOf(400), first)

            assertEquals(listOf(200.0), gramsLeft())
        }

    @Test
    fun edit_unsyncedEntrySyncedAgain_takesWhatTheEntryNowHolds() = runInBothOrders { first ->
        val old = recipe(cheese(100.0))
        val new = recipe(cheese(200.0))
        add(cheese(500.0))
        val id = log(old.servings(1.0).anonymize())
        announce(UserRecipeUpdatedEvent(new), first)
        assertEquals(listOf(400.0), gramsLeft())

        edit(id) { it.copy(snapshot = new.servings(1.0)) }

        assertEquals(listOf(300.0), gramsLeft())
    }

    @Test
    fun edit_onlyTheTimeOfDayAfterAResize_takesNoMore() = runInBothOrders { first ->
        add(loaf.weighing(1000.0))
        val id = log(loaf.packages(1.0))
        update(loafOf(1000), first)

        edit(id) { it.copy(timestamp = friday + 1.minutes) }
        assertEquals(listOf(500.0), gramsLeft())
        assertEquals(friday + 1.minutes, usedBy(id).taken.getValue(id).entryTimestamp)

        edit(id) { it.copy(timestamp = monday - 7.days) }
        assertEquals(listOf(1000.0), gramsLeft())
    }

    @Test
    fun resize_packageSizeRemoved_keepsTheWeight() {
        listOf(null, 0.grams.toAbsoluteQuantity()).forEach { unknown ->
            runInBothOrders { first ->
                add(loaf.packages(1.0))
                val synced = log(loaf.packages(0.2))
                val unsynced = log(loaf.packages(0.2).anonymize())
                log(loaf.servings(1.0))
                update(loafOf(400), first)

                update(
                    loaf.copy(
                        servingQuantity = 100.grams.toAbsoluteQuantity(),
                        packageQuantity = unknown,
                    ),
                    first,
                )
                assertEquals(listOf(190.0), gramsLeft())
                assertEquals(400.grams.toAbsoluteQuantity(), batches().single().added)

                edit(synced) { null }
                edit(unsynced) { null }
                assertEquals(listOf(350.0), gramsLeft())
            }
        }
    }

    @Test
    fun resize_packageSizeOfABatchInServingsRemoved_keepsWhatPackagesTook() =
        runInBothOrders { first ->
            add(loaf.servings(10.0))
            log(loaf.packages(0.2).anonymize())
            update(loafOf(400), first)
            assertEquals(listOf(420.0), gramsLeft())

            update(loaf.copy(packageQuantity = null), first)

            assertEquals(listOf(420.0), gramsLeft())
        }

    @Test
    fun resize_leavesNothingAtHome_nextFoodIsTakenAtWork() = runInBothOrders { first ->
        add(loaf.packages(1.0), stashId = home)
        log(loaf.weighing(450.0))
        update(loafOf(400), first)
        add(loafOf(400).packages(1.0), stashId = work)

        log(loafOf(400).packages(0.5))

        assertEquals(listOf(200.0), gramsLeft())
    }

    @Test
    fun resize_fromGramsToMilliliters_countsThemAsTheSame() = runInBothOrders { first ->
        add(loaf.packages(1.0))
        log(loaf.packages(0.5))
        log(loaf.servings(1.0))

        update(
            loaf.copy(
                servingQuantity = 40.milliliters.toAbsoluteQuantity(),
                packageQuantity = 400.milliliters.toAbsoluteQuantity(),
            ),
            first,
        )

        val batch = batches().single()
        assertEquals(160.0, batch.gramsLeft, absoluteTolerance = 1e-9)
        assertEquals(400.milliliters.toAbsoluteQuantity(), batch.added)
    }

    @Test
    fun resize_ingredientOfALoggedRecipe_leavesTheOtherIngredientAlone() =
        runInBothOrders { first ->
            val old = recipe(loafOf(400).packages(1.0), cheese(100.0))
            val new = recipe(loafOf(200).packages(1.0), cheese(100.0))
            add(loafOf(400).packages(3.0))
            add(cheese(290.0))
            listOf(old.servings(1.0), old.servings(1.0).anonymize(), old.weighing(250.0)).forEach {
                log(it)
            }
            assertEquals(listOf(200.0, 40.0), gramsLeft())

            update(loafOf(200), first)
            assertEquals(listOf(100.0, 40.0), gramsLeft())

            announce(UserRecipeUpdatedEvent(new), first)
            assertEquals(listOf(100.0, 40.0), gramsLeft())
        }

    @Test
    fun resize_dishAddedInServings_followsItsRecipe() = runInBothOrders { first ->
        val old = recipe(loafOf(400).packages(1.0), cheese(100.0))
        val new = recipe(loafOf(200).packages(1.0), cheese(100.0))
        add(old.servings(3.0))
        log(old.servings(1.0))

        announce(UserRecipeUpdatedEvent(new), first)

        assertEquals(listOf(new.servings(2.0).quantity), left())
        assertEquals(new.toSnapshot(), batches().single().snapshot.snapshot)
    }

    @Test
    fun rename_openBatches_showTheNewDetails() = runStashTest {
        add(loaf.weighing(500.0))
        add(loaf.packages(1.0).anonymize())
        val renamed = loaf.copy(name = FoodName(fallback = "Rye loaf"))

        update(renamed, First.Diary)

        assertEquals(List(2) { renamed.toSnapshot() }, batches().map { it.snapshot.snapshot })
    }

    @Test
    fun refresh_remoteProducts_resizesTheirBatches() = runInBothOrders { first ->
        val off =
            OpenFoodFactsProduct(
                id = OpenFoodFactsProductId("789"),
                name = FoodName(fallback = "Rice"),
                brand = null,
                nutritionFacts = NutritionFacts(),
                servingQuantity = null,
                packageQuantity = 400.grams.toAbsoluteQuantity(),
                thumbnail = null,
                image = null,
                source = "",
            )
        val fdc =
            FoodDataCentralProduct(
                id = FoodDataCentralProductId(1),
                name = "Oats",
                brand = null,
                barcode = null,
                source = "",
                nutritionFacts = NutritionFacts(),
                servingQuantity = null,
                packageQuantity = 300.grams.toAbsoluteQuantity(),
            )
        val packageOf500g = FoodSnapshotQuantity.Package(1.0, null, 500.grams.toAbsoluteQuantity())
        val entries =
            listOf(off.toSnapshot(), fdc.toSnapshot()).map {
                add(MeasuredFoodSnapshot(it, packageOf500g))
                log(MeasuredFoodSnapshot(it, packageOf500g.copy(packages = 0.5)))
            }

        announce(OpenFoodFactsProductUpdatedEvent(off), first)
        announce(FoodDataCentralProductUpdatedEvent(fdc), first)

        assertEquals(listOf(200.0, 150.0), gramsLeft())
        assertEquals(
            listOf(off.packageQuantity, fdc.packageQuantity),
            entries.map { diary.observe(it).first()?.snapshot?.quantity?.packageQuantity },
        )
    }

    @Test
    fun delete_product_removesItsBatchesAndKeepsUnsyncedEntriesWorking() =
        runInBothOrders { first ->
            DeleteStrategy.entries.forEach { strategy ->
                add(loaf.packages(1.0))
                val usedUp = log(loaf.packages(1.0).anonymize())
                add(loaf.packages(1.0).anonymize())
                val synced = log(loaf.packages(0.5))
                val unsynced = log(loaf.packages(0.25).anonymize())
                add(cheese(100.0))

                announce(UserProductDeletedEvent(loaf.id, strategy), first)

                assertEquals(BatchState.Removed, usedBy(usedUp).state)
                assertEquals(BatchState.Removed, usedBy(unsynced).state)
                assertEquals(
                    strategy == DeleteStrategy.Unlink,
                    diary.observe(synced).first() != null,
                )
                add(loaf.packages(1.0))
                listOf(usedUp, unsynced).forEach { id ->
                    edit(id) { it.copy(snapshot = loaf.packages(0.1).anonymize()) }
                    edit(id) { null }
                    assertNull(diary.observe(id).first())
                }
                assertEquals(500.0, gramsLeft().last())
                announce(UserProductDeletedEvent(loaf.id, strategy), first)
            }
            assertEquals(listOf(100.0, 100.0), gramsLeft())
        }

    @Test
    fun delete_ingredient_leavesTheOtherIngredientAlone() = runInBothOrders { first ->
        val old = recipe(loafOf(400).packages(1.0), cheese(100.0))
        add(loafOf(400).packages(3.0))
        add(cheese(190.0))
        log(old.servings(1.0))
        log(old.weighing(250.0))

        announce(UserProductDeletedEvent(loaf.id, DeleteStrategy.Delete), first)
        assertEquals(listOf(40.0), gramsLeft())

        announce(UserRecipeUpdatedEvent(recipe(cheese(100.0))), first)
        assertEquals(listOf(40.0), gramsLeft())
    }

    @Test
    fun delete_recipe_removesTheDishAndLeavesTheIngredients() = runStashTest {
        val toast = recipe(loafOf(400).packages(1.0), cheese(100.0))
        add(cheese(100.0))
        add(toast.servings(2.0))
        val writes = eventStore.storedAtOnce.size

        announce(UserRecipeDeletedEvent(recipeId, DeleteStrategy.Delete), First.Diary)

        assertEquals(listOf(weight(100.0)), left())
        // Only the removed batch.
        assertEquals(listOf(1), eventStore.storedAtOnce.drop(writes))
    }

    private val Batch.added: AbsoluteQuantity
        get() = snapshot.quantity.absoluteQuantity

    /** The only batch the entry used. */
    private suspend fun StashFixture.usedBy(id: FoodDiaryEntryId): Batch {
        test.runCurrent()
        return stash.observeStashesFor(id).first().batches.single { id in it.taken }
    }
}
