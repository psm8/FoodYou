package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.kilocalories
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import io.github.psm8.kcalibi.tracked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalTime

class EatingHabitsTest {
    private val snacks = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)

    @Test
    fun needsUsePeriod_withoutAGoal_moreThan2000KcalWithoutAChoice() {
        assertTrue(rice(2001.0).needsUsePeriod(remembered = ChosenPlan(), dailyGoal = null))
        assertFalse(rice(2000.0).needsUsePeriod(remembered = ChosenPlan(), dailyGoal = null))
        assertFalse(rice(5000.0).needsUsePeriod(ChosenPlan(UsePeriod.OneMeal), dailyGoal = null))
    }

    @Test
    fun needsUsePeriod_withAGoal_moreThanTheGoal() {
        val low = 1500.kilocalories
        val high = 3000.kilocalories

        assertTrue(rice(1501.0).needsUsePeriod(remembered = ChosenPlan(), low))
        assertFalse(rice(1500.0).needsUsePeriod(remembered = ChosenPlan(), low))
        assertFalse(rice(3000.0).needsUsePeriod(remembered = ChosenPlan(), high))
    }

    /** One kilocalorie per gram. */
    private fun rice(grams: Double) = food("Rice", grams(grams), kilocaloriesPer100g = 100.0)

    @Test
    fun otherFoodMeal_deletedOrNoLongerAllDay_isNotUsed() {
        val habits = EatingHabits(otherFoodMealId = snacks.id)
        val dinner = meal("Dinner", from = 16, until = 18)
        val timed =
            snacks.copy(timeWindow = Meal.TimeWindow.Range(LocalTime(10, 0), LocalTime(11, 0)))

        assertEquals(snacks, habits.otherFoodMealIn(MealPlan(listOf(dinner, snacks))))
        assertNull(habits.otherFoodMealIn(MealPlan(listOf(dinner))))
        assertNull(habits.otherFoodMealIn(MealPlan(listOf(dinner, timed))))
    }

    @Test
    fun remembered_onlyWhenItDiffersFromTheLastChoice() {
        val rice = checkNotNull(food("Rice", grams(1.0)).id.tracked)
        val oneMeal = ChosenPlan(UsePeriod.OneMeal, emptySet())
        val threeMonths = ChosenPlan(UsePeriod.Months(3), emptySet())
        val habits = EatingHabits(chosenPlans = mapOf(rice to threeMonths))
        fun remember(vararg choices: ChosenPlan) =
            habits.decide(EatingHabitsCommand.Remember(choices.map { rice to it }))

        assertEquals(emptyList(), remember(oneMeal, threeMonths))
        assertEquals(
            listOf(ChosenPlanRememberedEvent(rice, oneMeal)),
            remember(threeMonths, oneMeal),
        )
    }
}
