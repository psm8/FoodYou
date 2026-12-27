@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.extension.observe
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import com.maksimowiczm.foodyou.mealplan.domain.mealAt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Follows the [clock], also past midnight and into another time zone. */
fun MealPlan.observeCurrentMeal(clock: Clock): Flow<MealOnDay> =
    clock
        .observe(1.minutes)
        .map {
            val now = it.toLocalDateTime(TimeZone.currentSystemDefault())
            MealOnDay(now.date, mealAt(now.time))
        }
        .distinctUntilChanged()
