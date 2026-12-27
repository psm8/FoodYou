package io.github.psm8.kcalibi.dailygoal

import com.maksimowiczm.foodyou.common.domain.Energy
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.asEventSink
import com.maksimowiczm.foodyou.common.event.asHandler
import com.maksimowiczm.foodyou.common.observe
import com.maksimowiczm.foodyou.common.plus
import kotlin.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Every profile has its own daily goal, because Home shows the day of one profile. */
class DailyGoalService(private val eventStore: EventStore, eventNotifier: EventNotifier) {
    private val commandHandler =
        dailyGoalDecider.asHandler(eventStore, eventStore + eventNotifier.asEventSink())

    /** Sets or changes the goal from the day of [at] on. Earlier days keep theirs. */
    suspend fun setGoal(profileId: ProfileId, goal: Energy, at: Instant) =
        handle(profileId, DailyGoalCommand.Set(goal, today = at.toLocalDate()))

    /** Leaves the day of [at] and later ones without a goal. Earlier days keep theirs. */
    suspend fun removeGoal(profileId: ProfileId, at: Instant) =
        handle(profileId, DailyGoalCommand.Remove(today = at.toLocalDate()))

    fun observeGoals(profileId: ProfileId): Flow<DailyGoals> =
        eventStore
            .observe<DailyGoalEvent>(stream(profileId))
            .map { it.toDailyGoals() }
            .distinctUntilChanged()

    /** A goal must not be lost because the user left the screen right after confirming it. */
    private suspend fun handle(profileId: ProfileId, command: DailyGoalCommand) =
        withContext(NonCancellable) {
            val _ = commandHandler(stream(profileId), command)
        }

    private fun Instant.toLocalDate(): LocalDate =
        toLocalDateTime(TimeZone.currentSystemDefault()).date

    private fun stream(profileId: ProfileId) = "DailyGoal-${profileId.value}"
}
