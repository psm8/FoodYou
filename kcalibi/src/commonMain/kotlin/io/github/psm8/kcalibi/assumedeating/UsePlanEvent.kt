package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.domain.BatchId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Stored under a fixed name, so that the classes can be renamed and moved. See ADR-0003. */
@Serializable sealed interface UsePlanEvent : DomainEvent

/** [lastDay] is null for one meal. */
@Serializable
@SerialName("kcalibi.use-plan-set")
data class UsePlanSetEvent(
    val batchId: BatchId,
    val start: LocalDateTime,
    val lastDay: LocalDate?,
    val suitedMeals: Set<MealId>,
    val isDayOfPurchase: Boolean,
) : UsePlanEvent
