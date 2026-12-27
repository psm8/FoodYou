package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.StreamCommand
import com.maksimowiczm.foodyou.common.event.asEventSink
import com.maksimowiczm.foodyou.common.event.forStream
import com.maksimowiczm.foodyou.common.event.handleTogether
import com.maksimowiczm.foodyou.common.load
import com.maksimowiczm.foodyou.common.observe
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashId
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/** @property choice null when the user chose nothing, so that the last choice is used again. */
data class Purchase(val food: MeasuredFoodSnapshot, val choice: UseChoice? = null)

class AssumedEatingService(
    private val eventStore: EventStore,
    private val eventNotifier: EventNotifier,
    private val stashService: StashService,
    private val mealPlanService: MealPlanService,
    private val accountService: AccountService,
) {
    /**
     * Adds foods to a stash like [StashService.addFoods] and assumes them eaten. The batches, their
     * use plans and the choices to remember are stored in one write: a batch left without a plan
     * would never count as eaten.
     */
    suspend fun addFoods(purchases: List<Purchase>, stashId: StashId?, addedAt: Instant) =
        keepRunning {
            val remember =
                EatingHabitsCommand.Remember(
                    purchases.mapNotNull { (food, choice) ->
                        val id = food.id.tracked
                        if (id == null || choice == null) null else id to choice
                    }
                )
            val habits = loadHabits()
            val habitsAfter = habits.decide(remember).fold(habits, EatingHabits::apply)

            stashService.addFoods(purchases.map { it.food }, stashId, addedAt) { batches ->
                val plans =
                    batches.zip(purchases) { batch, (food, chosen) ->
                        val choice = chosen ?: habitsAfter.choiceFor(food.id)
                        setPlan(
                            batch.id,
                            addedAt,
                            choice?.period,
                            choice?.suitedMeals.orEmpty(),
                        )
                    }
                plans + eatingHabitsDecider.forStream(HABITS_STREAM, remember)
            }
        }

    /**
     * Changes the use plan of a batch, or gives it its first one, and remembers the choice for the
     * food. Without a [period], the plan keeps its last day.
     */
    suspend fun changeUsePlan(
        id: BatchId,
        period: UsePeriod?,
        suitedMeals: Set<MealId>,
        at: Instant,
    ) = keepRunning {
        val batch = stashService.observeBatches().first().find { it.id == id }
        if (batch != null) {
            val food = batch.snapshot.id
            val choice =
                UseChoice(
                    period = period ?: loadHabits().choiceFor(food)?.period ?: UsePeriod.OneMeal,
                    suitedMeals = suitedMeals,
                )
            val remember =
                EatingHabitsCommand.Remember(listOfNotNull(food.tracked?.let { it to choice }))
            store(
                setPlan(id, at, period, suitedMeals),
                eatingHabitsDecider.forStream(HABITS_STREAM, remember),
            )
        }
    }

    suspend fun forgetFood(food: FoodSnapshotId.Tracked) =
        store(eatingHabitsDecider.forStream(HABITS_STREAM, EatingHabitsCommand.Forget(food)))

    /** Sends food without suited meals to an all-day meal, or by time of day when it is null. */
    suspend fun chooseOtherFoodMeal(mealId: MealId?) = keepRunning {
        val command = EatingHabitsCommand.ChooseOtherFoodMeal(mealId)
        store(eatingHabitsDecider.forStream(HABITS_STREAM, command))
    }

    fun observeHabits(): Flow<EatingHabits> =
        eventStore.observe<EatingHabitsEvent>(HABITS_STREAM).map { it.toEatingHabits() }

    /** Observes the assumed portions of a day. Only the first profile has any. */
    fun observePortions(profileId: ProfileId, date: LocalDate): Flow<List<AssumedPortion>> =
        combine(
                observeBatchPlans(),
                observeHabits(),
                mealPlanService.observe(),
                accountService.observe(),
            ) { batchPlans, habits, mealPlan, account ->
                if (mealPlan == null || account?.profiles?.firstOrNull()?.id != profileId)
                    emptyList()
                else {
                    val meals = AssumedMeals(mealPlan, habits.otherFoodMealIn(mealPlan))
                    batchPlans.flatMap { (batch, usePlans) ->
                        assumedPortions(batch, usePlans, meals, days = date..date)
                    }
                }
            }
            .distinctUntilChanged()

    /** Observes the current use plan of each batch that is assumed eaten. */
    fun observeUsePlans(): Flow<Map<BatchId, UsePlan>> =
        observeBatchPlans().map { batchPlans ->
            batchPlans.entries.associate { (batch, usePlans) -> batch.id to usePlans.last() }
        }

    /** The batches with food left that have a use plan. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeBatchPlans(): Flow<Map<Batch, UsePlans>> =
        stashService.observeBatches().flatMapLatest { batches ->
            eventStore
                .observeAll(batches.map { usePlanStream(it.id) })
                .map { eventsByStream ->
                    batches
                        .associateWith { batch ->
                            eventsByStream[usePlanStream(batch.id)]
                                .orEmpty()
                                .filterIsInstance<UsePlanEvent>()
                                .toUsePlans()
                        }
                        .filterValues { it.isNotEmpty() }
                }
                .distinctUntilChanged()
        }

    private fun setPlan(
        id: BatchId,
        at: Instant,
        period: UsePeriod?,
        suitedMeals: Set<MealId>,
    ): StreamCommand =
        usePlanDecider.forStream(
            usePlanStream(id),
            UsePlanCommand.SetPlan(
                id,
                at,
                TimeZone.currentSystemDefault(),
                period,
                suitedMeals,
            ),
        )

    private suspend fun store(vararg commands: StreamCommand) =
        handleTogether(
            commands.toList(),
            store = eventStore,
            afterStore = eventNotifier.asEventSink(),
        )

    /** A choice must not be lost because the user left the screen right after confirming it. */
    private suspend fun keepRunning(block: suspend () -> Unit) =
        withContext(NonCancellable) { block() }

    private suspend fun loadHabits(): EatingHabits =
        eventStore.load<EatingHabitsEvent>(HABITS_STREAM).toEatingHabits()

    private fun usePlanStream(id: BatchId) = "UsePlan-${id.value}"

    private companion object {
        private const val HABITS_STREAM = "EatingHabits"
    }
}
