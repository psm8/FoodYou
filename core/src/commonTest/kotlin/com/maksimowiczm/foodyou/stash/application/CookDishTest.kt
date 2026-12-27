package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.stash.StashFixture
import com.maksimowiczm.foodyou.stash.bread
import com.maksimowiczm.foodyou.stash.cheese
import com.maksimowiczm.foodyou.stash.domain.BatchAmountCorrectedEvent
import com.maksimowiczm.foodyou.stash.domain.BatchCheck
import com.maksimowiczm.foodyou.stash.domain.BatchCommand
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashCorrectionReason
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.friday
import com.maksimowiczm.foodyou.stash.packages
import com.maksimowiczm.foodyou.stash.recipe
import com.maksimowiczm.foodyou.stash.runStashTest
import com.maksimowiczm.foodyou.stash.servings
import com.maksimowiczm.foodyou.stash.toast
import com.maksimowiczm.foodyou.stash.weight
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first

/** Toast has two parts of bread and one of cheese. */
class CookDishTest {
    @Test
    fun dishInServings_takesItsShareInTheSameWriteAsUsedInADish() = runStashTest {
        add(bread(1000.0))
        add(cheese(500.0))
        val writes = eventStore.storedAtOnce.size

        cook(toast(servings(3.0)))

        assertEquals(listOf(400, 200, 900), gramsLeft())
        assertEquals(writes + 1, eventStore.storedAtOnce.size)
        val corrected = batches().take(2).map { corrections(it.id).single().reason }
        assertEquals(List(2) { StashCorrectionReason.UsedInDish }, corrected)
    }

    @Test
    fun lessThanTheDishNeeds_isTakenAsFarAsItGoes() = runStashTest {
        add(bread(150.0))

        cook(toast(300.0))

        assertEquals(listOf(300), gramsLeft())
    }

    @Test
    fun ingredientsNotTakenOut_stay() = runStashTest {
        add(bread(1000.0))

        add(toast(300.0))

        assertEquals(listOf(1000, 300), gramsLeft())
    }

    @Test
    fun severalBatches_theOldestIsUsedFirst() = runStashTest {
        add(bread(500.0), addedAt = friday)
        add(bread(150.0))

        cook(toast(300.0))

        assertEquals(listOf(450, 300), gramsLeft())
    }

    @Test
    fun breadInTwoStashes_isTakenFromTheFirstAlsoForADishInTheOther() = runStashTest {
        add(bread(500.0), stashId = home)
        add(bread(500.0), stashId = work)

        cook(toast(300.0), stashId = work)

        assertEquals(listOf(home to 300, work to 500, work to 300), leftByStash())
    }

    @Test
    fun recipeInTheRecipe_isTakenAsADishOrElseAsItsIngredients() = runStashTest {
        val dinner = recipe("Dinner", weight(400.0), toast(300.0), cheese(100.0))
        add(cheese(1000.0))
        add(toast(300.0))

        cook(dinner)
        assertEquals(listOf(900, 400), gramsLeft())

        // Without toast its 100 g of cheese are needed too.
        cook(dinner)
        assertEquals(listOf(700, 400, 400), gramsLeft())
    }

    @Test
    fun earlierBatchOfTheDish_isNotAnIngredientOfTheNewOne() = runStashTest {
        add(toast(300.0))
        add(bread(1000.0))

        cook(toast(300.0))

        assertEquals(listOf(300, 800, 300), gramsLeft())
    }

    @Test
    fun ingredientsInPackagesAndMillilitres_areTakenInTheUnitOfTheBatch() = runStashTest {
        fun milk(count: Double) =
            cheese(0.0).copy(quantity = FoodSnapshotQuantity.Volume(count.milliliters, null, null))
        add(bread(packages(2.0)))
        add(milk(1000.0))

        cook(recipe("Soup", weight(350.0), bread(packages(1.0)), milk(200.0)))

        assertEquals(listOf(packages(1.5), milk(900.0).quantity, weight(350.0)), left())
    }

    @Test
    fun twoDishesInOneList_shareWhatThereIs() = runStashTest {
        add(bread(300.0))

        cook(toast(300.0), recipe("Bread soup", weight(400.0), bread(100.0)))

        assertEquals(listOf(300, 400), gramsLeft())
    }

    @Test
    fun breadBoughtInTheSameList_isNotUsed() = runStashTest {
        add(bread(100.0))
        val ids = listOf(BatchId(), BatchId())

        stash.addFoods(
            listOf(bread(1000.0), toast(300.0)),
            stashId = null,
            friday,
            ids,
            dishes = setOf(ids[1]),
        )

        assertEquals(listOf(1000, 300), gramsLeft())
    }

    @Test
    fun sameDishSavedAgain_takesItsIngredientsOnce() = runStashTest {
        add(bread(1000.0))
        val id = BatchId()

        repeat(2) { cook(toast(300.0), ids = listOf(id)) }

        assertEquals(listOf(800, 300), gramsLeft())
    }

    @Test
    fun checkedInTheSameList_comparesWithWhatTheDishLeft() = runStashTest {
        add(bread(1000.0))
        val writes = eventStore.storedAtOnce.size

        val found = cookAndCheck(toast(900.0), leftGrams = 400.0)

        assertEquals(400, found)
        assertEquals(listOf(400, 900), gramsLeft())
        assertEquals(writes + 1, eventStore.storedAtOnce.size)
    }

    @Test
    fun checkFindsBreadTheDishShouldHaveUsedUp_leavesIt() = runStashTest {
        add(bread(600.0))

        val found = cookAndCheck(toast(900.0), leftGrams = 50.0)

        assertEquals(0, found)
        assertEquals(listOf(50, 900), gramsLeft())
        val correction = corrections(batches().first().id).single()
        assertEquals(StashCorrectionReason.UsedInDish, correction.reason)
    }

    /** Returns how much bread the check was given. */
    private suspend fun StashFixture.cookAndCheck(
        dish: MeasuredFoodSnapshot,
        leftGrams: Double,
    ): Int {
        var found = 0
        val stashId = stash.observeStashes().first().single().id
        val add = BatchCommand.Add(BatchId(), stashId, dish, friday)
        stash.checkBatches(diary::creationOf, dishes = listOf(add)) { open, _ ->
            found = open.single().amountLeft.absoluteQuantity.forceWeight().grams.roundToInt()
            BatchChecksToStore(
                listOf(BatchCheck(open.single(), emptyList(), leftGrams.grams)),
                emptyList(),
            )
        }
        return found
    }

    private suspend fun StashFixture.cook(
        vararg dishes: MeasuredFoodSnapshot,
        stashId: StashId? = null,
        ids: List<BatchId> = dishes.map { BatchId() },
    ) = stash.addFoods(dishes.toList(), stashId, addedAt = friday, ids, dishes = ids.toSet())

    private suspend fun StashFixture.gramsLeft() = leftByStash().map { it.second }

    private suspend fun StashFixture.leftByStash() =
        batches().map {
            it.stashId to it.amountLeft.absoluteQuantity.forceWeight().grams.roundToInt()
        }

    private suspend fun StashFixture.corrections(id: BatchId) =
        eventStore.load("Batch-${id.value}").filterIsInstance<BatchAmountCorrectedEvent>()
}
