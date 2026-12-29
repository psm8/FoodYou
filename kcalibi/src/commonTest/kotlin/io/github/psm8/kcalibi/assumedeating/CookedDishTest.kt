package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.photologging.domain.PhotoPurpose
import com.maksimowiczm.foodyou.stash.application.NewDiaryEntry
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.EntryStashes
import com.maksimowiczm.foodyou.stash.domain.StashId
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone

class CookedDishTest {
    private val breakfast = meal("Breakfast", from = 7, until = 9)
    private val dinner = meal("Dinner", from = 16, until = 19)
    private val fixture = EatingFixture(breakfast, dinner)

    private val mondayAt8 = instant("2026-01-05T08:00")
    private val mondayAt17 = instant("2026-01-05T17:00")
    private val tuesdayAt12 = instant("2026-01-06T12:00")
    private val wednesdayAt12 = instant("2026-01-07T12:00")
    private val wednesdayAt17 = instant("2026-01-07T17:00")

    private val oneDinner = ChosenPlan(UsePeriod.OneMeal, setOf(dinner.id))
    private val aWeekOfDinners = ChosenPlan(UsePeriod.Days(7), setOf(dinner.id))

    /** 500 g of pasta and 300 g of tomatoes. */
    private val stew = recipe(grams(800.0), pasta(500.0), food("Tomatoes", grams(300.0)))

    @Test
    fun stewWith500gOf1000gPasta_leaves500gAssumedAndLogsNothing() = fixture.runConnectedTest {
        fixture.add(pasta(1000.0), oneDinner, mondayAt17)
        assertEquals(listOf("Pasta" to 1000), fixture.leftByName())

        fixture.cook(stew, mondayAt17)
        testScheduler.runCurrent()

        assertEquals(listOf("Pasta" to 500, "Recipe" to 800), fixture.leftByName())
        assertEquals(listOf(5 to 500, 5 to 800), fixture.assumedByDay())
        assertEquals(emptyList(), fixture.logged())
    }

    @Test
    fun declined_addsOnlyTheDish() = fixture.runConnectedTest {
        fixture.add(pasta(1000.0), oneDinner, mondayAt17)

        fixture.cook(stew, mondayAt17, takesIngredients = false)

        assertEquals(listOf("Pasta" to 1000, "Recipe" to 800), fixture.leftByName())
    }

    @Test
    fun dish_isSpreadOverItsOwnUsePlan() = fixture.runConnectedTest {
        fixture.add(pasta(1000.0), oneDinner, mondayAt17)

        fixture.cook(stew, mondayAt17, ChosenPlan(UsePeriod.Days(4), setOf(dinner.id)))

        assertEquals(
            listOf(5 to 500) + List(4) { 5 + it to 200 },
            fixture.assumedByDay(),
        )
    }

    @Test
    fun cookedOnTheThirdDay_keepsThePastDinnersAndLowersTheComingOnes() = fixture.runConnectedTest {
        fixture.add(pasta(1400.0), aWeekOfDinners, mondayAt8)

        fixture.cook(stew, wednesdayAt12)

        assertEquals(
            listOf(5 to 200, 6 to 200) + List(5) { 7 + it to 100 },
            fixture.pastaByDay(),
        )
    }

    @Test
    fun pastaAllAssumedForYesterday_losesOnlyWhatIsInTheStew() = fixture.runConnectedTest {
        fixture.add(pasta(1000.0), oneDinner, mondayAt17)

        fixture.cook(stew, tuesdayAt12)

        assertEquals(listOf(5 to 500), fixture.pastaByDay())
    }

    @Test
    fun moreCookedThanTheComingDinnersHave_takesItFromTheLatestPastOnes() =
        fixture.runConnectedTest {
            fixture.add(pasta(700.0), aWeekOfDinners, mondayAt8)

            fixture.cook(stew, instant("2026-01-09T12:00"))

            // 400 g was assumed for 4 past dinners, but only 200 g can have been eaten.
            assertEquals(listOf(5 to 100, 6 to 100), fixture.pastaByDay())
        }

    @Test
    fun cookedTwice_lowersOnlyTheDinnersAfterEachTime() = fixture.runConnectedTest {
        fixture.add(pasta(2100.0), aWeekOfDinners, mondayAt8)

        fixture.cook(stew, wednesdayAt12)
        fixture.cook(stew, instant("2026-01-09T12:00"))

        // 300 g until Tuesday, then (2100 - 600 - 500) / 5 = 200 g, then (600 - 500) / 3.
        assertEquals(
            listOf(5 to 300, 6 to 300, 7 to 200, 8 to 200, 9 to 33, 10 to 33, 11 to 33),
            fixture.pastaByDay(),
        )
    }

    @Test
    fun settledDaysLoggedAfterCooking_everyDayStaysAsItWas() = fixture.runConnectedTest {
        fixture.add(pasta(1400.0), aWeekOfDinners, mondayAt8)
        fixture.cook(stew, wednesdayAt12)
        val before = fixture.pastaByDay()

        fixture.service.logSettledDays(instant("2026-01-15T12:00"))
        testScheduler.runCurrent()

        val logged = fixture.logged().map { it.day to it.snapshot }.filter { it.second.isPasta }
        assertEquals(listOf(5, 6, 7), logged.map { it.first })
        assertEquals(
            before,
            logged.map { (day, food) -> day to food.grams.roundToInt() } + fixture.pastaByDay(),
        )
    }

    @Test
    fun settledDayLoggedAfterTwoDishesUsedMoreThanWasComing_everyDayStaysAsItWas() =
        fixture.runConnectedTest {
            fixture.add(pasta(1000.0), ChosenPlan(UsePeriod.Days(4), setOf(dinner.id)), mondayAt8)
            fixture.cook(
                recipe(grams(250.0), pasta(250.0)),
                instant("2026-01-08T12:00"),
            )
            fixture.cook(
                recipe(grams(300.0), pasta(300.0)),
                instant("2026-01-09T12:00"),
            )
            assertEquals(listOf(5 to 250, 6 to 200), fixture.pastaByDay())

            fixture.service.logSettledDays(instant("2026-01-13T12:00"))
            testScheduler.runCurrent()

            assertEquals(listOf(250), fixture.logged().map { it.snapshot.grams.roundToInt() })
            assertEquals(listOf(6 to 200), fixture.pastaByDay())
        }

    @Test
    fun planChangedOnTheFirstDayAfterCooking_countsWhatTheDishUsed() = fixture.runConnectedTest {
        fixture.add(pasta(1400.0), aWeekOfDinners, mondayAt8)
        fixture.cook(stew, instant("2026-01-05T12:00"))
        val pasta = fixture.stashService.observeBatches().first().first().id

        fixture.service.changeUsePlan(
            pasta,
            ChosenPlan(UsePeriod.Days(2), setOf(breakfast.id, dinner.id)),
            instant("2026-01-05T13:00"),
        )

        // Breakfast was over before the dish, so it has a quarter of all the pasta.
        assertEquals(350, fixture.portions().first { it.food.isPasta }.food.grams.roundToInt())
    }

    @Test
    fun checkedAfterCookingAndTravellingBackADay_spreadsOnlyWhatIsFound() =
        fixture.runConnectedTest {
            fixture.add(pasta(1400.0), aWeekOfDinners, mondayAt8)
            fixture.cook(stew, instant("2026-01-08T12:00"))

            fixture.service.checkFoods(
                listOf(pastaLeft(500.0)),
                wednesdayAt12,
                isTracked = true,
            )

            assertEquals(List(5) { 7 + it to 100 }, fixture.pastaByDay())
        }

    @Test
    fun planChangedAfterCooking_keepsPastDinners() = fixture.runConnectedTest {
        fixture.add(pasta(1400.0), aWeekOfDinners, mondayAt8)
        fixture.cook(stew, wednesdayAt12)
        val pasta = fixture.stashService.observeBatches().first().first().id

        fixture.service.changeUsePlan(
            pasta,
            ChosenPlan(UsePeriod.Days(2)),
            instant("2026-01-08T12:00"),
        )

        assertEquals(
            listOf(5 to 200, 6 to 200, 7 to 100, 8 to 200, 9 to 200),
            fixture.pastaByDay(),
        )
    }

    @Test
    fun appKilledRightAfterTheWrite_savingAgainFindsTheDishAndTakesNothingTwice() =
        fixture.runConnectedTest {
            fixture.add(pasta(1400.0), aWeekOfDinners, mondayAt8)
            val id = BatchId()
            fixture.eventStore.isKilledAfterWrite = true
            assertFailsWith<IllegalStateException> {
                fixture.cook(stew, wednesdayAt12, id = id)
            }

            val reopened = fixture.reopened()
            repeat(2) { reopened.cook(stew, wednesdayAt12, id = id) }

            assertEquals(listOf("Pasta" to 900, "Recipe" to 800), reopened.leftByName())
            assertEquals(900, reopened.pastaByDay().sumOf { it.second })
        }

    @Test
    fun dishAndPastaInOneCheck_pastaInTheDishIsNotLoggedAsEaten() = fixture.runConnectedTest {
        fixture.add(pasta(1400.0), aWeekOfDinners, mondayAt8)
        val dish = NewFood(BatchId(), purchase(stew, oneDinner, true), fixture.home())

        repeat(2) {
            fixture.service.checkFoods(
                listOf(pastaLeft(900.0)),
                wednesdayAt12,
                isTracked = true,
                listOf(dish),
            )
        }
        testScheduler.runCurrent()

        assertEquals(emptyList(), fixture.logged())
        assertEquals(listOf("Pasta" to 900, "Recipe" to 800), fixture.leftByName())
        // 5 dinners from Wednesday to Sunday.
        assertEquals(List(5) { 7 + it to 180 }, fixture.pastaByDay())
        assertEquals(oneDinner, fixture.service.observeHabits().first().choiceFor(stew.id))
        assertEquals(listOf(7 to 800), fixture.dishByDay())
    }

    @Test
    fun appKilledRightAfterACheckWithNewFood_savingAgainFindsTheFoodOnce() =
        fixture.runConnectedTest {
            fixture.add(pasta(1000.0), oneDinner, mondayAt17)
            val rice = food("Rice", grams(300.0))
            val new = NewFood(BatchId(), purchase(rice, oneDinner, false), fixture.home())
            val checks = listOf(pastaLeft(400.0))
            fixture.eventStore.isKilledAfterWrite = true
            assertFailsWith<IllegalStateException> {
                fixture.service.checkFoods(checks, wednesdayAt12, isTracked = true, listOf(new))
            }

            val reopened = fixture.reopened()
            repeat(2) {
                reopened.service.checkFoods(checks, wednesdayAt12, isTracked = true, listOf(new))
            }

            assertEquals(listOf("Pasta" to 400, "Rice" to 300), reopened.leftByName())
        }

    @Test
    fun photosOfTheDishAPlateOfItAndTheLeftPasta_countEachOnceInAnyOrder() {
        listOf(0, 1, 2).forEach { rotation ->
            val fixture = EatingFixture(breakfast, dinner)
            fixture.runConnectedTest {
                fixture.add(pasta(1000.0), oneDinner, wednesdayAt12)
                val photos =
                    listOf(
                        ConfirmedPhoto.New(
                            FoodDiaryEntryId(),
                            null,
                            purchase(stew, oneDinner, true),
                        ),
                        eaten(fixture, stew.copy(quantity = grams(400.0))),
                        ConfirmedPhoto.Left(FoodDiaryEntryId(), fixture.home(), pasta(250.0)),
                    )
                val ordered = photos.drop(rotation) + photos.take(rotation)

                repeat(2) {
                    fixture.service.savePhotos(
                        ordered,
                        wednesdayAt17,
                        isTracked = true,
                        packagingWeights = emptyList(),
                    )
                }
                testScheduler.runCurrent()

                // 500 g for the stew in the pot and 250 g for the one on the plate.
                assertEquals(listOf("Pasta" to 250, "Recipe" to 800), fixture.leftByName())
                assertEquals(listOf(stew.id), fixture.logged().map { it.snapshot.id })
            }
        }
    }

    @Test
    fun appKilledRightAfterSavingAPhotoOfADish_restoringTheListFindsTheDish() =
        fixture.runConnectedTest {
            fixture.add(pasta(1000.0), oneDinner, mondayAt17)
            val photo =
                ConfirmedPhoto.New(FoodDiaryEntryId(), null, purchase(stew, oneDinner, true))
            fixture.eventStore.isKilledAfterWrite = true
            assertFailsWith<IllegalStateException> {
                fixture.service.savePhotos(
                    listOf(photo),
                    wednesdayAt17,
                    isTracked = true,
                    packagingWeights = emptyList(),
                )
            }

            val reopened = fixture.reopened()
            repeat(2) { reopened.service.restoreSavedFood(listOf(photo.id)) }

            assertEquals(listOf("Pasta" to 500, "Recipe" to 800), reopened.leftByName())
        }

    @Test
    fun dishAndNewPastaInOnePhotoList_dishTakesOnlyTheOldPasta() = fixture.runConnectedTest {
        fixture.add(pasta(200.0), oneDinner, mondayAt17)

        fixture.service.savePhotos(
            listOf(
                ConfirmedPhoto.New(
                    FoodDiaryEntryId(),
                    null,
                    purchase(pasta(1000.0), oneDinner, false),
                ),
                ConfirmedPhoto.New(FoodDiaryEntryId(), null, purchase(stew, oneDinner, true)),
            ),
            wednesdayAt17,
            isTracked = true,
            packagingWeights = emptyList(),
        )

        assertEquals(
            setOf("Pasta" to 1000, "Recipe" to 800),
            fixture.leftByName().toSet(),
        )
    }

    @Test
    fun photoOfPastaNextToADish_isComparedWithWhatTheDishLeaves() = fixture.runConnectedTest {
        fixture.add(pasta(1000.0), oneDinner, mondayAt17)
        val left = ConfirmedPhoto.Left(FoodDiaryEntryId(), fixture.home(), pasta(500.0))
        val dish = ConfirmedPhoto.New(FoodDiaryEntryId(), null, purchase(stew, oneDinner, true))

        val comparison =
            fixture
                .stashes()
                .compare(
                    fixture.home(),
                    pasta(0.0).id,
                    PhotoPurpose.Left,
                    listOf(left, dish),
                    TimeZone.currentSystemDefault(),
                )

        assertEquals(500, comparison.expected.grams.roundToInt())
    }

    @Test
    fun offer_says500gOfPasta() = fixture.runConnectedTest {
        fixture.add(pasta(1000.0), oneDinner, mondayAt17)

        val offer = assertNotNull(fixture.stashes().offerIngredients(stew, emptyList()))

        assertEquals(listOf(pasta(500.0)), offer.ingredients)
        assertEquals(listOf("Home"), offer.stashes.map { it.name })
        assertEquals(false, offer.isShort)
    }

    @Test
    fun offer_pastaInTwoBatchesButTooLittle_saysAllOfItAndThatItIsShort() =
        fixture.runConnectedTest {
            fixture.add(pasta(100.0), oneDinner, mondayAt8)
            fixture.add(pasta(200.0), oneDinner, mondayAt17)

            val offer = assertNotNull(fixture.stashes().offerIngredients(stew, emptyList()))

            assertEquals(listOf(300), offer.ingredients.map { it.grams.roundToInt() })
            assertTrue(offer.isShort)
        }

    @Test
    fun offer_nothingLeftByTheDishBefore_isNotMade() = fixture.runConnectedTest {
        fixture.add(pasta(500.0), oneDinner, mondayAt17)

        assertNull(fixture.stashes().offerIngredients(stew, cookedBefore = listOf(stew)))
        assertNull(fixture.stashes().offerIngredients(pasta(500.0), emptyList()))
    }

    private fun pasta(grams: Double) = food("Pasta", grams(grams))

    private val MeasuredFoodSnapshot.isPasta: Boolean
        get() = snapshot.name.fallback == "Pasta"

    private fun purchase(
        food: MeasuredFoodSnapshot,
        choice: ChosenPlan,
        takesIngredients: Boolean,
    ) = Purchase(food, choice, ChosenPlan(), takesIngredients)

    private suspend fun EatingFixture.add(
        food: MeasuredFoodSnapshot,
        choice: ChosenPlan,
        at: Instant,
    ) = service.addFoods(listOf(purchase(food, choice, false)), stashId = null, at)

    private suspend fun EatingFixture.cook(
        dish: MeasuredFoodSnapshot,
        at: Instant,
        choice: ChosenPlan = oneDinner,
        takesIngredients: Boolean = true,
        id: BatchId = BatchId(),
    ) = service.addFoods(listOf(NewFood(id, purchase(dish, choice, takesIngredients), null)), at)

    private suspend fun pastaLeft(grams: Double) =
        FoodCheck(
            fixture.home(),
            pasta(0.0).id,
            FoodLeft.Amount(grams(grams)),
            isThrownAway = false,
        )

    private fun eaten(fixture: EatingFixture, food: MeasuredFoodSnapshot) =
        ConfirmedPhoto.Eaten(
            NewDiaryEntry(
                FoodDiaryEntryCommand.Create(
                    FoodDiaryEntryId(),
                    setOf(fixture.first.id),
                    food,
                    dinner.id,
                    wednesdayAt17,
                ),
                source = null,
            )
        )

    private suspend fun EatingFixture.home(): StashId =
        stashService.observeStashes().first().first().id

    private suspend fun EatingFixture.stashes() =
        EntryStashes(
            stashService.observeStashes().first(),
            stashService.observeBatches().first(),
            released = emptySet(),
        )

    private suspend fun EatingFixture.leftByName() =
        stashService.observeBatches().first().map {
            val left = it.snapshot.copy(quantity = it.amountLeft)
            left.snapshot.name.fallback to left.grams.roundToInt()
        }

    private suspend fun EatingFixture.assumedByDay() = portions().byDay()

    private suspend fun EatingFixture.pastaByDay() = portions().filter { it.food.isPasta }.byDay()

    private suspend fun EatingFixture.dishByDay() = portions().filterNot { it.food.isPasta }.byDay()

    private fun List<AssumedPortion>.byDay() = map { it.date.day to it.food.grams.roundToInt() }
}
