package io.github.psm8.kcalibi.features.assumedeating

import androidx.compose.runtime.saveable.SaverScope
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import io.github.psm8.kcalibi.assumedeating.ChosenPlan
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UsePlanFormTest {
    private val breakfast = MealId()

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
    fun choice_hasOnlyWhatWasTouched() {
        assertEquals(ChosenPlan(), UsePlanForm().choice)
        assertEquals(
            ChosenPlan(UsePeriod.Days(3)),
            UsePlanForm().withPeriod(UsePeriod.Days(3)).choice,
        )
        assertEquals(
            ChosenPlan(suitedMeals = setOf(breakfast)),
            UsePlanForm(suitedMeals = setOf(breakfast)).choice,
        )
    }

    @Test
    fun screens_canSaveAndRestoreTheForm() {
        val form = UsePlanForm(customDays = "45", suitedMeals = setOf(breakfast))

        val saved = with(usePlanFormSaver) { SaverScope { true }.save(form) }

        assertEquals(form, usePlanFormSaver.restore(checkNotNull(saved)))
    }
}
