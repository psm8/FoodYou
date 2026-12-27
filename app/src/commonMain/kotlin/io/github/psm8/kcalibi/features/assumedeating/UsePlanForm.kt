package io.github.psm8.kcalibi.features.assumedeating

import com.maksimowiczm.foodyou.mealplan.domain.MealId
import io.github.psm8.kcalibi.assumedeating.UseChoice
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import kotlinx.serialization.Serializable

/**
 * What the user changed in a use plan. Null means not touched.
 *
 * @property customDays the typed number of days, null when another period is chosen.
 */
@Serializable
data class UsePlanForm(
    private val presetPeriod: UsePeriod? = null,
    val customDays: String? = null,
    val suitedMeals: Set<MealId>? = null,
) {
    /** Null also while the typed number of days cannot be used. */
    val period: UsePeriod?
        get() =
            if (customDays == null) presetPeriod
            else customDays.toIntOrNull()?.takeIf { it in 1..MAX_DAYS }?.let(UsePeriod::Days)

    fun withPeriod(period: UsePeriod) = copy(presetPeriod = period, customDays = null)

    fun isComplete(mustChoosePeriod: Boolean): Boolean =
        period != null || customDays == null && !mustChoosePeriod

    /** The choice for a purchase, or null when nothing was touched. */
    fun choice(last: UseChoice?): UseChoice? =
        if (this == UsePlanForm()) null
        else
            UseChoice(
                period = period ?: last?.period ?: UsePeriod.OneMeal,
                suitedMeals = suitedMeals ?: last?.suitedMeals.orEmpty(),
            )

    private companion object {
        /** Longer than any food lasts, and short enough to go through every meal quickly. */
        const val MAX_DAYS = 999
    }
}
