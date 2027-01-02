package io.github.psm8.kcalibi.assumedeating

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How long a purchase lasts. Stored in events, so its names are fixed. */
@Serializable
sealed interface UsePeriod {
    @Serializable @SerialName("one-meal") data object OneMeal : UsePeriod

    @Serializable
    @SerialName("days")
    data class Days(val count: Int) : UsePeriod {
        init {
            require(count > 0) { "A use period needs at least one day" }
        }
    }

    @Serializable
    @SerialName("months")
    data class Months(val count: Int) : UsePeriod {
        init {
            require(count > 0) { "A use period needs at least one month" }
        }
    }
}

/** For a purchase of which nobody has said how long it lasts. */
val defaultUsePeriod: UsePeriod = UsePeriod.OneMeal

/**
 * For food without a use plan of which nobody has said how long it lasts. Not [defaultUsePeriod],
 * because such a batch can be large.
 */
internal val usePeriodForFoodWithoutUsePlan: UsePeriod = UsePeriod.Days(7)

/** The last day when [firstDay] counts as the first one, or null for a single meal. */
internal fun UsePeriod.lastDayFrom(firstDay: LocalDate): LocalDate? {
    val dayAfter =
        when (this) {
            UsePeriod.OneMeal -> return null
            is UsePeriod.Days -> firstDay.plus(count, DateTimeUnit.DAY)
            is UsePeriod.Months -> firstDay.plus(count, DateTimeUnit.MONTH)
        }
    return dayAfter.minus(1, DateTimeUnit.DAY)
}
