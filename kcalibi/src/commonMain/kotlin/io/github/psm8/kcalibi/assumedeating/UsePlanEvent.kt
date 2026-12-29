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

/**
 * A leftover check started the spread again. The earlier use plans no longer count, but their last
 * day and suited meals stay. [loggedMeals] are meals of that day that have their food in the diary.
 */
@Serializable
@SerialName("kcalibi.use-plan-restarted")
data class UsePlanRestartedEvent(
    val batchId: BatchId,
    val start: LocalDateTime,
    val loggedMeals: Set<MealId>,
) : UsePlanEvent

/** A dish used [grams] of the batch at [at], so they are not assumed eaten any more. */
@Serializable
@SerialName("kcalibi.used-in-dish")
data class UsedInDishEvent(
    val batchId: BatchId,
    val at: LocalDateTime,
    val grams: Double,
) : UsePlanEvent

/** The diary has everything that was assumed for the days [before] this one. */
@Serializable
@SerialName("kcalibi.settled-days-logged")
data class SettledDaysLoggedEvent(val batchId: BatchId, val before: LocalDate) : UsePlanEvent
