package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.forStream
import com.maksimowiczm.foodyou.common.load
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashId
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

class AssumedEatingService(
    private val eventStore: EventStore,
    private val stashService: StashService,
    private val mealPlanService: MealPlanService,
    private val accountService: AccountService,
) {
    /**
     * Adds foods to a stash like [StashService.addFoods] and assumes them eaten. Each batch and its
     * use plan are stored in one write: a batch left without one would never count as eaten.
     */
    suspend fun addFoods(
        snapshots: List<MeasuredFoodSnapshot>,
        stashId: StashId?,
        addedAt: Instant,
    ) {
        stashService.addFoods(snapshots, stashId, addedAt) { batch ->
            usePlanDecider.forStream(
                usePlanStream(batch.id),
                UsePlanCommand.Create(batch.id, start = batch.addedAt),
            )
        }
    }

    /** Observes the assumed portions of a day. Only the first profile has any. */
    fun observePortions(profileId: ProfileId, date: LocalDate): Flow<List<AssumedPortion>> =
        combine(
                observeUsePlans(),
                mealPlanService.observe(),
                accountService.observe(),
            ) { usePlans, mealPlan, account ->
                if (mealPlan == null || account?.profiles?.firstOrNull()?.id != profileId)
                    emptyList()
                else
                    usePlans
                        .flatMap { (batch, usePlan) ->
                            assumedPortions(
                                batch,
                                usePlan,
                                mealPlan,
                                TimeZone.currentSystemDefault(),
                            )
                        }
                        .filter { it.date == date }
            }
            .distinctUntilChanged()

    /** Observes which batches are assumed eaten. */
    fun observeAssumedBatches(): Flow<Set<BatchId>> =
        observeUsePlans().map { usePlans ->
            usePlans.keys.map { it.id }.toSet()
        }

    /** The batches with food left that have a use plan. */
    private fun observeUsePlans(): Flow<Map<Batch, UsePlan>> =
        stashService.observeBatches().map { batches ->
            buildMap {
                batches.forEach { batch ->
                    val events = eventStore.load<UsePlanEvent>(usePlanStream(batch.id))
                    events.toUsePlan()?.let { put(batch, it) }
                }
            }
        }

    private fun usePlanStream(id: BatchId) = "UsePlan-${id.value}"
}
