package io.github.psm8.kcalibi.features.dailygoal

import com.maksimowiczm.foodyou.common.domain.EnergyUnit
import com.maksimowiczm.foodyou.common.domain.food.NutrientValue.Companion.toNutrientValue
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.kilocalories
import com.maksimowiczm.foodyou.features.home.ui.HomeFoodState
import com.maksimowiczm.foodyou.features.home.ui.HomeMealState
import com.maksimowiczm.foodyou.features.home.ui.HomeUiState
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryId
import io.github.psm8.kcalibi.dailygoal.DailyGoalEvent
import io.github.psm8.kcalibi.dailygoal.DailyGoalRemovedEvent
import io.github.psm8.kcalibi.dailygoal.DailyGoalSetEvent
import io.github.psm8.kcalibi.dailygoal.toDailyGoals
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant

class GoalCardUiStateTest {
    private val date = LocalDate(2026, 1, 10)
    private val now = date.atTime(12, 0).toInstant(TimeZone.currentSystemDefault())

    @Test
    fun foodWithoutKnownCalories_leavesTheSumOfTheOthers() {
        assertEquals(500, card(500.0, null).total)
        assertEquals(null, card(null).total)
        assertEquals(null, card(null).left)
        assertEquals(0, card().total)
    }

    @Test
    fun inKilojoules_convertsTheDayAndTheGoal() {
        assertEquals(
            GoalCardUiState(total = 4184, assumed = 0, goal = 8368, hasGoalToday = true),
            card(1000.0, unit = EnergyUnit.Kilojoules),
        )
    }

    @Test
    fun left_isTheDifferenceOfTheNumbersShown() {
        assertEquals(1, card(1999.4).left)
        assertEquals(0, card(2000.4).left)
        assertEquals(-500, card(2500.4).left)
    }

    @Test
    fun hasGoalToday_followsTodayWhenYesterdayIsShown() {
        val yesterday = date.minus(1, DateTimeUnit.DAY)
        fun yesterdayAfter(vararg changes: DailyGoalEvent) =
            HomeUiState(date = yesterday, dailyGoals = changes.asIterable().toDailyGoals())
                .goalCard(EnergyUnit.Kilocalories, now)

        val setToday = yesterdayAfter(DailyGoalSetEvent(date, kilocalories = 2000.0))
        assertEquals(null, setToday.goal)
        assertTrue(setToday.hasGoalToday)

        val removedToday =
            yesterdayAfter(
                DailyGoalSetEvent(yesterday, kilocalories = 2000.0),
                DailyGoalRemovedEvent(date),
            )
        assertEquals(2000, removedToday.goal)
        assertFalse(removedToday.hasGoalToday)
    }

    private fun card(vararg kilocalories: Double?, unit: EnergyUnit = EnergyUnit.Kilocalories) =
        HomeUiState(
                date = date,
                meals = listOf(HomeMealState.Unlinked(kilocalories.map(::food))),
                dailyGoals = listOf(DailyGoalSetEvent(date, kilocalories = 2000.0)).toDailyGoals(),
            )
            .goalCard(unit, now)

    private fun food(kilocalories: Double?) =
        HomeFoodState.QuickAdd(
            id = HomeFoodState.Id.QuickAdd(QuickFoodDiaryEntryId(Uuid.random())),
            time = LocalTime(12, 0),
            name = "Food",
            measuredNutritionFacts =
                NutritionFacts(energy = kilocalories?.kilocalories.toNutrientValue()),
        )
}
