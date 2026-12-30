package io.github.psm8.kcalibi.dailygoal

import com.maksimowiczm.foodyou.common.event.DomainEvent
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Stored under a fixed name, so that the classes can be renamed and moved. See ADR-0003. */
@Serializable
sealed interface DailyGoalEvent : DomainEvent {
    /** The first day it counts for. */
    val from: LocalDate
}

@Serializable
@SerialName("kcalibi.daily-goal-set")
data class DailyGoalSetEvent(override val from: LocalDate, val kilocalories: Double) :
    DailyGoalEvent

@Serializable
@SerialName("kcalibi.daily-goal-removed")
data class DailyGoalRemovedEvent(override val from: LocalDate) : DailyGoalEvent
