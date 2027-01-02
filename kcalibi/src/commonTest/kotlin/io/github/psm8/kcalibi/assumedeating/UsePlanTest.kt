package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.mealplan.domain.MealId
import io.github.psm8.kcalibi.stash.domain.BatchId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone

class UsePlanTest {
    private val id = BatchId()
    private val warsaw = TimeZone.of("Europe/Warsaw")
    private val breakfast = MealId()
    private val dinner = MealId()

    @Test
    fun addedAroundMidnight_startsOnTheLocalDay() {
        assertStart("2026-01-10T23:59", addedAt = "2026-01-10T22:59:00Z")
        assertStart("2026-01-11T00:00", addedAt = "2026-01-10T23:00:00Z")
    }

    @Test
    fun addedAroundTheChangeToSummerTime_startsAtTheTimeOnTheClock() {
        // 02:00 became 03:00.
        assertStart("2026-03-29T01:59", addedAt = "2026-03-29T00:59:00Z")
        assertStart("2026-03-29T03:00", addedAt = "2026-03-29T01:00:00Z")
    }

    @Test
    fun lastDay_countsTheFirstDay() {
        fun lastDay(period: UsePeriod) = period.lastDayFrom(LocalDate(2026, 1, 31))

        assertEquals(LocalDate(2026, 2, 2), lastDay(UsePeriod.Days(3)))
        assertEquals(LocalDate(2026, 2, 6), lastDay(UsePeriod.Days(7)))
        assertEquals(LocalDate(2026, 3, 16), lastDay(UsePeriod.Days(45)))
        assertEquals(LocalDate(2026, 2, 27), lastDay(UsePeriod.Months(1)))
        assertEquals(LocalDate(2026, 4, 29), lastDay(UsePeriod.Months(3)))
        assertEquals(null, lastDay(UsePeriod.OneMeal))
    }

    @Test
    fun suitedMealsChangedLater_keepsTheLastDayAndTheEarlierPlan() {
        val plans =
            plansAfter(
                set("2026-01-10T12:00:00Z", UsePeriod.Days(7), breakfast),
                set("2026-01-12T12:00:00Z", period = null, dinner),
            )

        assertEquals(listOf(setOf(breakfast), setOf(dinner)), plans.map { it.suitedMeals })
        assertEquals(List(2) { LocalDate(2026, 1, 16) }, plans.map { it.lastDay })
    }

    @Test
    fun changedOnTheDayOfPurchase_countsAsIfItHadBeenAddedLikeThat() {
        val plans =
            plansAfter(
                set("2026-01-10T12:00:00Z", UsePeriod.OneMeal),
                set("2026-01-10T18:00:00Z", UsePeriod.Days(3), dinner),
            )

        assertEquals(
            listOf(
                UsePlan(
                    LocalDateTime(2026, 1, 10, 13, 0),
                    LocalDate(2026, 1, 12),
                    setOf(dinner),
                    isDayOfPurchase = true,
                )
            ),
            plans,
        )
    }

    @Test
    fun samePlanSetAgain_changesNothing() {
        val week = set("2026-01-10T12:00:00Z", UsePeriod.Days(7), dinner)
        val unchanged = set("2026-01-12T12:00:00Z", period = null, dinner)

        assertEquals(emptyList(), usePlanDecider.decide(unchanged, plansAfter(week)))
    }

    @Test
    fun changedAfterTravellingWest_startsNoEarlierThanTheCurrentPlan() {
        val week = set("2026-01-10T12:00:00Z", UsePeriod.Days(7))
        val changed = set("2026-01-12T12:00:00Z", UsePeriod.Days(10))
        val inNewYork =
            set("2026-01-12T13:00:00Z", UsePeriod.Days(3))
                .copy(timeZone = TimeZone.of("America/New_York"))

        assertEquals(
            LocalDateTime(2026, 1, 12, 13, 0),
            plansAfter(week, changed, inNewYork).last().start,
        )
    }

    @Test
    fun foodWithoutAUsePlan_isNotTreatedAsBoughtOnTheDayOfItsFirstPlan() {
        val firstPlan = set("2026-03-10T12:00:00Z", UsePeriod.Days(7))
        val sameDay = set("2026-03-10T13:00:00Z", UsePeriod.Days(3))

        assertEquals(listOf(false), plansAfter(firstPlan).map { it.isDayOfPurchase })
        assertEquals(listOf(false), plansAfter(firstPlan, sameDay).map { it.isDayOfPurchase })
    }

    @Test
    fun restarted_keepsOnlyTheEndAndTheMealsOfTheLastPlan() {
        val plans =
            plansAfter(
                set("2026-01-10T12:00:00Z", UsePeriod.Days(3), breakfast),
                set("2026-01-11T12:00:00Z", UsePeriod.Days(7), dinner),
                restart("2026-01-13T12:00:00Z", dinner),
            )

        assertEquals(
            listOf(
                UsePlan(
                    LocalDateTime(2026, 1, 13, 13, 0),
                    LocalDate(2026, 1, 17),
                    setOf(dinner),
                    isDayOfPurchase = false,
                    loggedMeals = setOf(dinner),
                )
            ),
            plans,
        )
    }

    @Test
    fun loggedMeal_countsForTheRestOfThatDayOnly() {
        val checked =
            arrayOf(
                set("2026-01-10T12:00:00Z", UsePeriod.Days(7)),
                restart("2026-01-10T17:00:00Z", dinner),
            )
        val checkedAgain = restart("2026-01-10T17:30:00Z", null)
        val changed = set("2026-01-10T17:30:00Z", UsePeriod.Days(3))
        val nextDay = restart("2026-01-11T07:00:00Z", null)

        assertEquals(setOf(dinner), plansAfter(*checked, checkedAgain).single().loggedMeals)
        assertEquals(setOf(dinner), plansAfter(*checked, changed).single().loggedMeals)
        assertEquals(emptySet(), plansAfter(*checked, nextDay).single().loggedMeals)
    }

    @Test
    fun restartedTwiceAtTheSameTime_changesNothingTheSecondTime() {
        val restart = restart("2026-01-10T17:00:00Z", dinner)
        val plans = plansAfter(set("2026-01-10T12:00:00Z", UsePeriod.Days(7)), restart)

        assertEquals(emptyList(), usePlanDecider.decide(restart, plans))
    }

    @Test
    fun restartedAfterTravellingWest_startsNoEarlierThanTheCurrentPlan() {
        val inNewYork =
            restart("2026-01-10T13:00:00Z", null).copy(timeZone = TimeZone.of("America/New_York"))

        assertEquals(
            LocalDateTime(2026, 1, 10, 13, 0),
            plansAfter(set("2026-01-10T12:00:00Z", UsePeriod.Days(7)), inNewYork).single().start,
        )
    }

    private fun restart(at: String, loggedMealId: MealId?) =
        UsePlanCommand.Restart(id, Instant.parse(at), warsaw, loggedMealId)

    private fun assertStart(expected: String, addedAt: String) =
        assertEquals(
            listOf(UsePlanSetEvent(id, LocalDateTime.parse(expected), null, setOf(dinner), true)),
            usePlanDecider.decide(
                set(addedAt, UsePeriod.OneMeal, dinner).copy(addedAt = Instant.parse(addedAt)),
                emptyList(),
            ),
        )

    private fun set(at: String, period: UsePeriod?, vararg suited: MealId) =
        UsePlanCommand.SetPlan(
            batchId = id,
            addedAt = Instant.parse("2026-01-10T12:00:00Z"),
            at = Instant.parse(at),
            timeZone = warsaw,
            choice = ChosenPlan(period, suited.toSet()),
        )

    private fun plansAfter(vararg commands: UsePlanCommand): UsePlans =
        commands.fold(usePlanDecider.initialState) { plans, command ->
            usePlanDecider.decide(command, plans).fold(plans, usePlanDecider.evolve)
        }
}
