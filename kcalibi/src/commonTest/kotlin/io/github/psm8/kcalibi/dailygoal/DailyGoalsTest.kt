package io.github.psm8.kcalibi.dailygoal

import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.domain.EnergyUnit
import com.maksimowiczm.foodyou.common.domain.kilocalories
import com.maksimowiczm.foodyou.common.domain.kilojoules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.datetime.LocalDate

class DailyGoalsTest {
    @Test
    fun loweredFrom2200To2000Today_yesterdayStillHas2200() {
        val goals = goalsAfter(set(2200, day(5)), set(2000, day(10)))

        assertEquals(2200.kilocalories, goals.goalOn(day(9)))
        assertEquals(2000.kilocalories, goals.goalOn(day(10)))
        assertEquals(2000.kilocalories, goals.goalOn(day(11)))
    }

    @Test
    fun changedTwiceOnOneDay_theLastOneCountsAndYesterdayKeepsItsGoal() {
        val goals = goalsAfter(set(2200, day(5)), set(1500, day(10)), set(2000, day(10)))

        assertEquals(2200.kilocalories, goals.goalOn(day(9)))
        assertEquals(2000.kilocalories, goals.goalOn(day(10)))
    }

    @Test
    fun removedToday_onlyEarlierDaysHaveAGoal() {
        val goals = goalsAfter(set(2200, day(5)), DailyGoalCommand.Remove(day(10)))

        assertEquals(2200.kilocalories, goals.goalOn(day(9)))
        assertNull(goals.goalOn(day(10)))
        assertNull(goals.goalOn(day(11)))
    }

    @Test
    fun setAgain2DaysAfterBeingRemoved_theDaysBetweenHaveNone() {
        val goals =
            goalsAfter(set(2200, day(5)), DailyGoalCommand.Remove(day(10)), set(2000, day(12)))

        assertEquals(2200.kilocalories, goals.goalOn(day(9)))
        assertNull(goals.goalOn(day(11)))
        assertEquals(2000.kilocalories, goals.goalOn(day(12)))
    }

    @Test
    fun dayBeforeTheFirstGoal_hasNone() {
        val goals = goalsAfter(set(2200, day(5)))

        assertNull(goals.goalOn(day(4)))
        assertEquals(2200.kilocalories, goals.goalOn(day(5)))
    }

    @Test
    fun changedAfterFlyingWestToTheDayBefore_countsFromThatDayOn() {
        val goals = goalsAfter(set(2200, day(5)), set(1500, day(10)), set(2000, day(9)))

        assertEquals(2200.kilocalories, goals.goalOn(day(8)))
        assertEquals(2000.kilocalories, goals.goalOn(day(9)))
        assertEquals(2000.kilocalories, goals.goalOn(day(10)))
    }

    @Test
    fun set_zeroOrMoreThan10000Kcal_isRejected() {
        assertFailsWith<IllegalArgumentException> { goalsAfter(set(0, day(5))) }
        assertFailsWith<IllegalArgumentException> { goalsAfter(set(10_001, day(5))) }
    }

    @Test
    fun parse_acceptsWholeNumbersUpTo10000Kcal() {
        fun parse(text: String) = parseDailyGoal(text, EnergyUnit.Kilocalories)

        assertEquals(Ok(2000.kilocalories), parse(" 2000 "))
        assertEquals(Ok(10_000.kilocalories), parse("10000"))
        assertEquals(Err(DailyGoalError.TooLarge), parse("10001"))
        assertEquals(Err(DailyGoalError.TooLarge), parse("99999999999"))
        assertEquals(Err(DailyGoalError.NotPositive), parse("0"))
        assertEquals(Err(DailyGoalError.NotPositive), parse("-2000"))
        listOf("", "abc", "2000.5", "NaN").forEach {
            assertEquals(Err(DailyGoalError.NotANumber), parse(it), it)
        }
    }

    @Test
    fun parse_inKilojoules_countsTheLimitInKilocalories() {
        assertEquals(Ok(8368.kilojoules), parseDailyGoal("8368", EnergyUnit.Kilojoules))
        assertEquals(
            Err(DailyGoalError.TooLarge),
            parseDailyGoal("41841", EnergyUnit.Kilojoules),
        )
    }

    private fun day(day: Int) = LocalDate(2026, 1, day)

    private fun set(kilocalories: Int, today: LocalDate) =
        DailyGoalCommand.Set(kilocalories.kilocalories, today)

    private fun goalsAfter(vararg commands: DailyGoalCommand): DailyGoals =
        commands.fold(dailyGoalDecider.initialState) { goals, command ->
            dailyGoalDecider.decide(command, goals).fold(goals, dailyGoalDecider.evolve)
        }
}
