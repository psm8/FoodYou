package io.github.psm8.kcalibi.features.assumedeating

import com.maksimowiczm.foodyou.mealplan.domain.MealId
import io.github.psm8.kcalibi.assumedeating.UseChoice
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UsePlanFormTest {
    private val breakfast = MealId()
    private val threeMonths = UseChoice(UsePeriod.Months(3), setOf(breakfast))

    @Test
    fun customDays_areUsedOnlyWhenTheNumberIsPossible() {
        assertEquals(UsePeriod.Days(45), UsePlanForm(customDays = "45").period)
        listOf("", "0", "-3", "1000", "x").forEach {
            val form = UsePlanForm(customDays = it)
            assertNull(form.period, it)
            assertFalse(form.isComplete(mustChoosePeriod = false), it)
        }
    }

    @Test
    fun questionHowLongItLasts_hasToBeAnswered() {
        val onlyMeals = UsePlanForm(suitedMeals = setOf(breakfast))

        assertFalse(onlyMeals.isComplete(mustChoosePeriod = true))
        assertTrue(onlyMeals.isComplete(mustChoosePeriod = false))
        assertTrue(onlyMeals.withPeriod(UsePeriod.OneMeal).isComplete(mustChoosePeriod = true))
    }

    @Test
    fun choice_takesWhatWasNotTouchedFromTheLastOne() {
        // Nothing to remember when the user chose nothing.
        assertNull(UsePlanForm().choice(threeMonths))
        assertEquals(
            UseChoice(UsePeriod.Days(3), setOf(breakfast)),
            UsePlanForm().withPeriod(UsePeriod.Days(3)).choice(threeMonths),
        )
        assertEquals(
            UseChoice(UsePeriod.Months(3), emptySet()),
            UsePlanForm(suitedMeals = emptySet()).choice(threeMonths),
        )
    }
}
