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

/**
 * @property choice what the user chose for it. Only this is remembered.
 * @property lastChoice what the user was shown, used for what [choice] leaves open.
 */
data class Purchase(
    val food: MeasuredFoodSnapshot,
    val choice: ChosenPlan = ChosenPlan(),
    val lastChoice: ChosenPlan,
)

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
            stashService.addFoods(purchases.map { it.food }, stashId, addedAt) { batches ->
                batches.zip(purchases) { batch, (_, choice, lastChoice) ->
                    setPlan(batch.id, addedAt = addedAt, at = addedAt, choice.or(lastChoice))
                } + remember(purchases.map { (food, choice) -> food.id to choice })
            }
        }

    /**
     * Changes the use plan of a batch, or gives it its first one, and remembers the [choice] for
     * the food. What the user did not choose stays as it is, in the plan and in what is remembered.
     * A first plan takes it from what is remembered.
     *
     * Does nothing when the batch was used up meanwhile, because no food is left to spread.
     */
    suspend fun changeUsePlan(id: BatchId, choice: ChosenPlan, at: Instant) = keepRunning {
        val batch = stashService.observeBatches().first().find { it.id == id }
        if (batch != null) {
            val food = batch.snapshot.id
            val hasPlan = eventStore.load<UsePlanEvent>(usePlanStream(id)).isNotEmpty()
            val planned = if (hasPlan) choice else choice.or(loadHabits().choiceFor(food))
            store(setPlan(id, batch.addedAt, at, planned), remember(listOf(food to choice)))
        }
    }

    /**
     * Says that the [portions] were not eaten, all in one write. Portions still to come can be
     * skipped too.
     */
    suspend fun skip(portions: List<AssumedPortion>) = changeSkips(portions, SkipCommand::Add)

    /** Takes back [skip] for the same [portions]. */
    suspend fun undoSkip(portions: List<AssumedPortion>) = changeSkips(portions, SkipCommand::Undo)

    private suspend fun changeSkips(
        portions: List<AssumedPortion>,
        command: (BatchId, Skip) -> SkipCommand,
    ) = keepRunning {
        val commands = portions.map {
            skipDecider.forStream(
                skipStream(it.batchId),
                command(it.batchId, Skip(it.date, it.mealId)),
            )
        }
        store(*commands.toTypedArray())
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
                observeAssumedBatches(),
                observeHabits(),
                mealPlanService.observe(),
                accountService.observe(),
            ) { batches, habits, mealPlan, account ->
                if (mealPlan == null || account?.profiles?.firstOrNull()?.id != profileId)
                    emptyList()
                else {
                    val meals = AssumedMeals(mealPlan, habits.otherFoodMealIn(mealPlan))
                    batches.flatMap { assumedPortions(it, meals, days = date..date) }
                }
            }
            .distinctUntilChanged()

    /** Observes the current use plan of each batch that is assumed eaten. */
    fun observeUsePlans(): Flow<Map<BatchId, UsePlan>> =
        observeAssumedBatches().map { batches ->
            batches.associate { it.batch.id to it.usePlans.last() }
        }

    /** The batches with food left that have a use plan. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeAssumedBatches(): Flow<List<AssumedBatch>> =
        stashService.observeBatches().flatMapLatest { batches ->
            eventStore
                .observeAll(batches.flatMap { listOf(usePlanStream(it.id), skipStream(it.id)) })
                .map { eventsByStream ->
                    batches
                        .map { batch ->
                            val plans = eventsByStream[usePlanStream(batch.id)].orEmpty()
                            val skips = eventsByStream[skipStream(batch.id)].orEmpty()
                            AssumedBatch(
                                batch,
                                plans.filterIsInstance<UsePlanEvent>().toUsePlans(),
                                skips.filterIsInstance<SkipEvent>().toSkips(),
                            )
                        }
                        .filter { it.usePlans.isNotEmpty() }
                }
                .distinctUntilChanged()
        }

    private fun setPlan(id: BatchId, addedAt: Instant, at: Instant, choice: ChosenPlan) =
        usePlanDecider.forStream(
            usePlanStream(id),
            UsePlanCommand.SetPlan(id, addedAt, at, TimeZone.currentSystemDefault(), choice),
        )

    private fun remember(choices: List<Pair<FoodSnapshotId, ChosenPlan>>) =
        eatingHabitsDecider.forStream(HABITS_STREAM, EatingHabitsCommand.Remember(choices))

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

    private fun skipStream(id: BatchId) = "Skip-${id.value}"

    private companion object {
        private const val HABITS_STREAM = "EatingHabits"
    }
}
