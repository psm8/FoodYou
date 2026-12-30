package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import io.github.psm8.kcalibi.packaging.PackagingWeight
import io.github.psm8.kcalibi.photologging.domain.PhotoPurpose
import io.github.psm8.kcalibi.photologging.domain.listedFoodIds
import io.github.psm8.kcalibi.stash.addFoods
import io.github.psm8.kcalibi.stash.application.NewDiaryEntry
import io.github.psm8.kcalibi.stash.domain.EntryStashes
import io.github.psm8.kcalibi.stash.domain.StashId
import io.github.psm8.kcalibi.stash.domain.StashListCommand
import io.github.psm8.kcalibi.stash.domain.StashSource
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class ConfirmedPhotosTest {
    private val breakfast = meal("Breakfast", from = 7, until = 10)
    private val dinner = meal("Dinner", from = 16, until = 19)
    private val fixture = EatingFixture(breakfast, dinner)

    private val mondayAt8 = instant("2026-01-05T08:00")
    private val wednesdayAt9 = instant("2026-01-07T09:00")
    private val aWeekOfDinners = ChosenPlan(UsePeriod.Days(7), setOf(dinner.id))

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
            listOf(Purchase(ham(200.0), aWeekOfDinners, ChosenPlan())),
            work,
            mondayAt8,
        )

        save(left(50.0).copy(stashId = work))

        assertEquals(listOf(50, 500), gramsLeft().sorted())
    }

    @Test
    fun appKilledRightAfterTheWrite_restoringAndSavingAgainLosesAndRepeatsNothing() =
        fixture.runPhotoTest {
            addHam(500.0)
            val cheese = food("Cheese", grams(100.0))
            service.addFoods(
                listOf(Purchase(cheese, aWeekOfDinners, ChosenPlan())),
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
            reopened.service.restoreSavedFood(list.map { photo -> photo.id })
            repeat(2) { reopened.save(*list) }
            it.testScheduler.runCurrent()

            assertEquals(listOf(60, 120, 300), reopened.gramsLeft().sorted())
            assertEquals(380, loggedByDay().sumOf { it.second })
        }

    @Test
    fun soupEatenAndLeftInOneList_nextMealGetsTheRestInAnyOrder() {
        val mondayAt17 = instant("2026-01-05T17:00")
        val mondayAt18 = instant("2026-01-05T18:00")
        val soup = food("Soup", grams(500.0))
        listOf(true, false).forEach { isEatenFirst ->
            val fixture = EatingFixture(breakfast, dinner)
            fixture.runPhotoTest {
                add(soup, addedAt = mondayAt17)
                val photos =
                    listOf(
                        eaten(soup.copy(quantity = grams(200.0)), dinner.id, mondayAt18),
                        ConfirmedPhoto.Left(
                            FoodDiaryEntryId(),
                            home(),
                            soup.copy(quantity = grams(300.0)),
                        ),
                    )

                service.savePhotos(
                    if (isEatenFirst) photos else photos.reversed(),
                    mondayAt18,
                    isTracked = true,
                    noPackaging,
                )

                assertEquals(listOf(5 to 200), loggedByDay())
                val assumed = portions().single()
                assertEquals(LocalDate(2026, 1, 6) to breakfast.id, assumed.date to assumed.mealId)
                assertEquals(300, assumed.food.rounded)
            }
        }
    }

    @Test
    fun almostAllHamThrownAway_leavesNoLastGrams() = fixture.runPhotoTest {
        addHam(300.0)

        save(thrownAway(298.0))

        assertEquals(emptyList(), gramsLeft())
        assertEquals(emptyList(), loggedByDay())
    }

    @Test
    fun leftPhotoSavedAndThenChangedToNew_isNotAddedToo() = fixture.runPhotoTest {
        addHam(500.0)
        val photo = left(120.0)
        save(photo)

        save(new(120.0).copy(id = photo.id))

        assertEquals(listOf(120), gramsLeft())
    }

    @Test
    fun newPhotoSavedAndThenChangedToLeft_isNotCheckedToo() = fixture.runPhotoTest {
        addHam(100.0)
        val photo = new(300.0)
        save(photo)

        save(left(300.0).copy(id = photo.id))

        assertEquals(listOf(100, 300), gramsLeft())
        assertEquals(emptyList(), loggedByDay())
    }

    @Test
    fun hamOnTheScale_isComparedWithWhatEatenAndThrownAwayFoodLeaves() = fixture.runPhotoTest {
        addHam(500.0)

        assertEquals(StashComparison(500.grams, isMore = false), compared(left(504.0)))
        assertEquals(StashComparison(500.grams, isMore = true), compared(left(260.0), left(260.0)))
        assertEquals(StashComparison(400.grams, isMore = true), compared(left(450.0), eaten(100.0)))
        assertEquals(StashComparison(100.grams, isMore = true), compared(left(300.0), eaten(400.0)))
        assertEquals(
            StashComparison(400.grams, isMore = true),
            compared(left(450.0), thrownAway(100.0)),
        )
        assertEquals(StashComparison(500.grams, isMore = true), compared(thrownAway(510.0)))
    }

    @Test
    fun hamEatenFromAnotherStash_isNotTakenFromTheCheckedOne() = fixture.runPhotoTest {
        addHam(500.0)
        val fromElsewhere =
            eaten(100.0).let {
                it.copy(entry = it.entry.copy(source = StashSource.NotFromStash))
            }

        assertEquals(
            StashComparison(500.grams, isMore = false),
            compared(left(450.0), fromElsewhere),
        )
    }

    @Test
    fun weightOfTheLast4gNotRead_theStashShouldStillHaveThem() = fixture.runPhotoTest {
        addHam(4.0)

        val comparison =
            stashes()
                .compare(
                    home(),
                    ham(0.0).id,
                    PhotoPurpose.Left,
                    photos = emptyList(),
                    TimeZone.currentSystemDefault(),
                )

        assertEquals(StashComparison(4.grams, isMore = false), comparison)
    }

    private suspend fun EatingFixture.stashes() =
        EntryStashes(
            stashService.observeStashes().first(),
            stashService.observeBatches().first(),
            released = emptySet(),
        )

    /** What the [checked] photo is compared with. */
    private suspend fun EatingFixture.compared(
        checked: ConfirmedPhoto.InStash,
        vararg others: ConfirmedPhoto,
    ): StashComparison {
        val home = home()
        val photos = (listOf(checked) + others).map { it.at(home) }
        val purpose =
            if (checked is ConfirmedPhoto.Left) PhotoPurpose.Left else PhotoPurpose.ThrownAway
        val timeZone = TimeZone.currentSystemDefault()
        val comparison = stashes().compare(home, checked.food.id, purpose, photos, timeZone)
        return comparison.copy(expected = comparison.expected.grams.roundToInt().toDouble().grams)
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
            listOf(Purchase(ham(grams), aWeekOfDinners, ChosenPlan())),
            stashId = null,
            mondayAt8,
        )

    private val noPackaging = emptyList<PackagingWeight>()

    private suspend fun EatingFixture.home() =
        stashService.observeStashes().first().firstOrNull()?.id ?: StashId()

    /** Photos of ham at home, unless they already name another stash. */
    private suspend fun EatingFixture.save(vararg photos: ConfirmedPhoto) {
        val home = home()
        service.savePhotos(photos.map { it.at(home) }, wednesdayAt9, isTracked = true, noPackaging)
    }

    private fun ConfirmedPhoto.at(home: StashId) =
        when (this) {
            is ConfirmedPhoto.Left if stashId == anyStash -> copy(stashId = home)
            is ConfirmedPhoto.ThrownAway if stashId == anyStash -> copy(stashId = home)
            else -> this
        }

    private val anyStash = StashId()

    private fun left(grams: Double) = ConfirmedPhoto.Left(FoodDiaryEntryId(), anyStash, ham(grams))

    private fun thrownAway(grams: Double) =
        ConfirmedPhoto.ThrownAway(FoodDiaryEntryId(), anyStash, ham(grams))

    private fun new(grams: Double) =
        ConfirmedPhoto.New(
            FoodDiaryEntryId(),
            stashId = null,
            Purchase(ham(grams), aWeekOfDinners, ChosenPlan()),
        )

    private fun eaten(grams: Double) = eaten(ham(grams), breakfast.id, wednesdayAt9)

    private fun eaten(food: MeasuredFoodSnapshot, mealId: MealId, at: Instant) =
        ConfirmedPhoto.Eaten(
            NewDiaryEntry(
                FoodDiaryEntryCommand.Create(
                    FoodDiaryEntryId(),
                    setOf(fixture.first.id),
                    food,
                    mealId,
                    at,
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
