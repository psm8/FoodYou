package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.photologging.domain.listedFoodIds
import com.maksimowiczm.foodyou.stash.application.NewDiaryEntry
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope

class ConfirmedPhotosTest {
    private val breakfast = meal("Breakfast", from = 7, until = 10)
    private val dinner = meal("Dinner", from = 16, until = 19)
    private val fixture = EatingFixture(breakfast, dinner)

    private val mondayAt8 = instant("2026-01-05T08:00")
    private val wednesdayAt9 = instant("2026-01-07T09:00")
    private val aWeekOfDinners = UseChoice(UsePeriod.Days(7), setOf(dinner.id))

    @Test
    fun ham500gWith120gLeft_logs380gAndAssumes120gForTheComingMeals() = fixture.runPhotoTest {
        addHam(500.0)

        save(left(120.0))

        assertEquals(listOf(5 to 190, 6 to 190), loggedByDay())
        assertEquals(listOf(120), gramsLeft())
        // 5 dinners from Wednesday to Sunday.
        assertEquals(List(5) { 7 + it to 24 }, assumedByDay())
    }

    @Test
    fun twoPacksOfHamOnTheScale_areLeftTogether() = fixture.runPhotoTest {
        addHam(500.0)

        save(left(120.0), left(80.0))

        assertEquals(300, loggedByDay().sumOf { it.second })
        assertEquals(listOf(200), gramsLeft())
    }

    @Test
    fun everyOrderOfFourPhotosOfHam_hasTheSameResult() {
        val photos = listOf(eaten(30.0), thrownAway(50.0), left(120.0), new(300.0))
        photos.permutations().forEach { ordered ->
            val fixture = EatingFixture(breakfast, dinner)
            fixture.runPhotoTest {
                addHam(500.0)

                save(*ordered.toTypedArray())
                it.testScheduler.runCurrent()

                assertEquals(listOf(120, 300), gramsLeft())
                assertEquals(
                    listOf(5 to 150, 6 to 150, 7 to 30),
                    loggedByDay().sortedBy { it.first },
                )
            }
        }
    }

    @Test
    fun secondPackOf300g_isAddedAndNothingIsLogged() = fixture.runPhotoTest {
        addHam(100.0)

        save(new(300.0))

        assertEquals(400, gramsLeft().sum())
        assertEquals(emptyList(), loggedByDay())
    }

    @Test
    fun hamEatenAndAddedWithoutAnyInTheStash_keepsTheWholeNewPack() = fixture.runPhotoTest {
        save(eaten(30.0), new(300.0))
        it.testScheduler.runCurrent()

        assertEquals(listOf(7 to 30), loggedByDay())
        assertEquals(listOf(300), gramsLeft())
    }

    @Test
    fun thrownAway140gOf700g_lowersEveryDinnerAndLogsNothing() = fixture.runPhotoTest {
        addHam(700.0)

        save(thrownAway(140.0))

        assertEquals(emptyList(), loggedByDay())
        assertEquals(listOf(560), gramsLeft())
        assertEquals(List(7) { 5 + it to 80 }, assumedByDay())
    }

    @Test
    fun thrownAwayMoreThanTheOlderPackHas_takesTheRestFromTheNewer() = fixture.runPhotoTest {
        addHam(100.0)
        addHam(200.0)

        save(thrownAway(150.0))

        assertEquals(listOf(150), gramsLeft())
    }

    @Test
    fun scaleShows2gLessThanExpected_changesNothing() = fixture.runPhotoTest {
        addHam(90.0)

        save(left(88.0))

        assertEquals(emptyList(), loggedByDay())
        assertEquals(listOf(90), gramsLeft())
    }

    @Test
    fun hamInTwoStashes_isCheckedInTheChosenOne() = fixture.runPhotoTest {
        val work = StashId()
        addHam(500.0)
        stashService.handle(StashListCommand.Create(work, "Work"))
        service.addFoods(
            listOf(Purchase(ham(200.0), aWeekOfDinners, UseChoice())),
            work,
            mondayAt8,
        )

        save(left(50.0).copy(stashId = work))

        assertEquals(listOf(50, 500), gramsLeft().sorted())
    }

    @Test
    fun appKilledAfterTheFirstWrite_savingAgainLosesAndRepeatsNothing() = fixture.runPhotoTest {
        addHam(500.0)
        val cheese = food("Cheese", grams(100.0))
        service.addFoods(
            listOf(Purchase(cheese, aWeekOfDinners, UseChoice())),
            stashId = null,
            mondayAt8,
        )
        val list =
            arrayOf(
                new(300.0),
                left(120.0),
                eaten(30.0),
                ConfirmedPhoto.ThrownAway(
                    FoodDiaryEntryId(),
                    home(),
                    cheese.copy(quantity = grams(40.0)),
                ),
            )
        eventStore.isKilledAfterWrite = true
        assertFailsWith<IllegalStateException> { save(*list) }

        val reopened = fixture.reopened()
        with(reopened) { it.connectDiary() }
        repeat(2) { reopened.save(*list) }
        it.testScheduler.runCurrent()

        assertEquals(listOf(60, 120, 300), reopened.gramsLeft().sorted())
        assertEquals(380, loggedByDay().sumOf { it.second })
    }

    @Test
    fun foodsInStashes_assumedFoodIsOfferedBeforeOlderFoodWithinTheLimit() = fixture.runPhotoTest {
        val old = List(60) { food("Old $it", grams(100.0)) }
        stashService.addFoods(old, stashId = null, addedAt = mondayAt8 - 1.minutes)
        repeat(2) { addHam(100.0) }

        val listed = listedFoodIds(service.foodsInStashes(), emptySet(), emptyList())

        assertEquals<List<FoodSnapshotId>>(
            listOf(ham(0.0).id) + old.take(49).map { it.id },
            listed,
        )
    }

    private fun ham(grams: Double) = food("Ham", grams(grams))

    private suspend fun EatingFixture.addHam(grams: Double) =
        service.addFoods(
            listOf(Purchase(ham(grams), aWeekOfDinners, UseChoice())),
            stashId = null,
            mondayAt8,
        )

    private suspend fun EatingFixture.home() =
        stashService.observeStashes().first().firstOrNull()?.id ?: StashId()

    /** Photos of ham at home, unless they already name another stash. */
    private suspend fun EatingFixture.save(vararg photos: ConfirmedPhoto) {
        val home = home()
        val atHome = photos.map {
            when (it) {
                is ConfirmedPhoto.Left if it.stashId == anyStash -> it.copy(stashId = home)
                is ConfirmedPhoto.ThrownAway if it.stashId == anyStash -> it.copy(stashId = home)
                else -> it
            }
        }
        service.savePhotos(atHome, wednesdayAt9, isTracked = true)
    }

    private val anyStash = StashId()

    private fun left(grams: Double) = ConfirmedPhoto.Left(FoodDiaryEntryId(), anyStash, ham(grams))

    private fun thrownAway(grams: Double) =
        ConfirmedPhoto.ThrownAway(FoodDiaryEntryId(), anyStash, ham(grams))

    private fun new(grams: Double) =
        ConfirmedPhoto.New(
            FoodDiaryEntryId(),
            stashId = null,
            Purchase(ham(grams), aWeekOfDinners, UseChoice()),
        )

    private fun eaten(grams: Double) =
        ConfirmedPhoto.Eaten(
            NewDiaryEntry(
                FoodDiaryEntryCommand.Create(
                    FoodDiaryEntryId(),
                    setOf(fixture.first.id),
                    ham(grams),
                    breakfast.id,
                    wednesdayAt9,
                ),
                source = null,
            )
        )

    private fun EatingFixture.loggedByDay() = logged().map { it.day to it.snapshot.rounded }

    private suspend fun EatingFixture.assumedByDay() =
        portions().map { it.date.day to it.food.rounded }

    private suspend fun EatingFixture.gramsLeft() =
        stashService.observeBatches().first().map { batch ->
            batch.snapshot.copy(quantity = batch.amountLeft).rounded
        }

    private val MeasuredFoodSnapshot.rounded: Int
        get() = grams.roundToInt()

    private fun EatingFixture.runPhotoTest(block: suspend EatingFixture.(TestScope) -> Unit) =
        runConnectedTest {
            block(this@runPhotoTest, this)
        }

    private fun <T> List<T>.permutations(): List<List<T>> =
        if (isEmpty()) listOf(emptyList())
        else flatMap { first -> (this - first).permutations().map { listOf(first) + it } }
}
