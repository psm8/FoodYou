package io.github.psm8.kcalibi.features.assumedeating

import com.maksimowiczm.foodyou.account.application.AccountService
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.UsePlan
import io.github.psm8.kcalibi.assumedeating.needsUsePeriod
import io.github.psm8.kcalibi.assumedeating.observeAssumedFoodProfile
import io.github.psm8.kcalibi.dailygoal.DailyGoalService
import io.github.psm8.kcalibi.dailygoal.DailyGoals
import io.github.psm8.kcalibi.stash.application.StashService
import io.github.psm8.kcalibi.stash.domain.Batch
import io.github.psm8.kcalibi.stash.domain.BatchId
import kotlin.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

/** A big purchase that counts in one meal, because the user has not chosen its use period. */
data class UnchosenUsePeriod(val batch: Batch, val usePlan: UsePlan)

/**
 * Finds the purchases that were added without the user, who still has to say how long they last.
 */
class UnchosenUsePeriodsQuery(
    private val stashService: StashService,
    private val assumedEatingService: AssumedEatingService,
    private val accountService: AccountService,
    private val dailyGoalService: DailyGoalService,
    private val clock: Clock,
) {
    fun observe(): Flow<Map<BatchId, UnchosenUsePeriod>> =
        combine(
            stashService.observeBatches(),
            assumedEatingService.observeUsePlans(),
            assumedEatingService.observeHabits(),
            dailyGoalService.observeAssumedFoodGoals(accountService),
        ) { batches, usePlans, habits, goals ->
            batches
                .mapNotNull { batch -> usePlans[batch.id]?.let { UnchosenUsePeriod(batch, it) } }
                .filter { (batch, usePlan) ->
                    batch.needsUsePeriod(
                        usePlan,
                        remembered = habits.choiceFor(batch.snapshot.id),
                        dailyGoal = goals.goalAt(clock.now()),
                    )
                }
                .associateBy { it.batch.id }
        }
}

/** The daily goals of the profile that assumed food belongs to. */
internal fun DailyGoalService.observeAssumedFoodGoals(
    accountService: AccountService
): Flow<DailyGoals> =
    accountService.observeAssumedFoodProfile().flatMapLatest { profileId ->
        if (profileId == null) flowOf(DailyGoals()) else observeGoals(profileId)
    }
