package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.StreamCommand
import com.maksimowiczm.foodyou.common.event.asEventSink
import com.maksimowiczm.foodyou.common.event.forStream
import com.maksimowiczm.foodyou.common.event.handleTogether
import com.maksimowiczm.foodyou.common.load
import com.maksimowiczm.foodyou.common.observe
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.application.AddedFoods
import com.maksimowiczm.foodyou.stash.application.BatchChecksToStore
import com.maksimowiczm.foodyou.stash.application.NewDiaryEntry
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchCommand
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.negligibleWeight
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
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable

/**
 * @property choice what the user chose for it. Only this is remembered.
 * @property lastChoice what the user was shown, used for what [choice] leaves open.
 * @property takesIngredients whether the ingredients of a dish leave the stashes, null when that
 *   was not offered.
 */
@Serializable
data class Purchase(
    val food: MeasuredFoodSnapshot,
    val choice: UseChoice = UseChoice(),
    val lastChoice: UseChoice,
    val takesIngredients: Boolean? = null,
)

/** A [purchase] with the [id] its batch gets, so that adding it can be repeated. */
data class NewFood(val id: BatchId, val purchase: Purchase, val stashId: StashId?)

class AssumedEatingService(
    private val eventStore: EventStore,
    private val eventNotifier: EventNotifier,
    private val stashService: StashService,
    private val mealPlanService: MealPlanService,
    private val accountService: AccountService,
    private val foodDiaryService: FoodDiaryService,
) {
    /**
     * Adds foods to a stash like [StashService.addFoods] and assumes them eaten. The batches, their
     * use plans and the choices to remember are stored in one write: a batch left without a plan
     * would never count as eaten. So is what dishes take out of the stashes. A food whose id in
     * [ids] was added before is left out.
     */
    suspend fun addFoods(
        purchases: List<Purchase>,
        stashId: StashId?,
        addedAt: Instant,
        ids: List<BatchId> = purchases.map { BatchId() },
    ) = keepRunning {
        addBatches(ids.zip(purchases) { id, food -> NewFood(id, food, stashId) }, stashId, addedAt)
    }

    private suspend fun addBatches(
        foods: List<NewFood>,
        stashId: StashId?,
        addedAt: Instant,
        alongside: List<StreamCommand> = emptyList(),
    ) =
        stashService.addFoods(
            snapshots = foods.map { it.purchase.food },
            stashId = stashId,
            addedAt = addedAt,
            ids = foods.map { it.id },
            dishes = foods.filter { it.purchase.takesIngredients == true }.map { it.id }.toSet(),
        ) { added ->
            plan(foods, added, addedAt) +
                added.usedInDishes.map { (id, weight) ->
                    usePlanDecider.forStream(usePlanStream(id), takeOut(id, addedAt, weight))
                } +
                alongside
        }

    /** The use plans of the [foods] that are [added], and what to remember of them. */
    private fun plan(foods: List<NewFood>, added: AddedFoods, at: Instant): List<StreamCommand> {
        val ids = added.batches.map { it.id }.toSet()
        val planned = foods.filter { it.id in ids }
        if (planned.isEmpty()) return emptyList()
        return planned.map { (id, purchase) ->
            setPlan(id, addedAt = at, at = at, purchase.choice.or(purchase.lastChoice))
        } + remember(planned.map { it.purchase.food.id to it.purchase.choice })
    }

    private fun takeOut(id: BatchId, at: Instant, weight: Weight) =
        UsePlanCommand.TakeOut(id, at, TimeZone.currentSystemDefault(), weight)

    /**
     * Changes the use plan of a batch, or gives it its first one, and remembers the [choice] for
     * the food. What the user did not choose stays as it is, in the plan and in what is remembered.
     * A first plan takes it from what is remembered.
     *
     * Does nothing when the batch was used up meanwhile, because no food is left to spread.
     */
    suspend fun changeUsePlan(id: BatchId, choice: UseChoice, at: Instant) = keepRunning {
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

    /**
     * Saves leftover checks of several foods, each checked once. All of them are stored in one
     * write or, when that fails, none. Can be repeated: what was logged is not gone any more. A
     * food that was used up meanwhile is left out, because its food is logged already.
     *
     * The [dishes] are added in the same write, and take their ingredients out before the rest is
     * compared: what is in a dish was not eaten.
     *
     * Everything is logged for the first profile. It follows later changes to the food if
     * [isTracked], except on old days.
     */
    suspend fun checkFoods(
        checks: List<FoodCheck>,
        at: Instant,
        isTracked: Boolean,
        dishes: List<NewFood> = emptyList(),
    ) =
        saveChecks(at, isTracked, dishes = dishes) { batches, meals, now ->
            checks.flatMap { (stashId, food, left, isThrownAway) ->
                val ofFood = batches.filter {
                    it.batch.isOf(stashId, food)
                }
                checkLeftovers(ofFood, left, isThrownAway, meals, now)
            }
        }

    /**
     * Saves a leftover check of one batch, whatever other batches of its food there are. What is
     * gone was eaten, unless it [isThrownAway].
     */
    suspend fun checkBatch(
        id: BatchId,
        left: FoodSnapshotQuantity,
        isThrownAway: Boolean,
        at: Instant,
        isTracked: Boolean,
    ) =
        saveChecks(at, isTracked) { batches, meals, now ->
            val batch = batches.filter { it.batch.id == id }
            checkLeftovers(batch, FoodLeft.Amount(left), isThrownAway, meals, now)
        }

    /**
     * Saves scale photos in any order. New dishes take their ingredients out of the stash first and
     * then food eaten in a chosen meal, then the rest is compared with what is left, and new food
     * is added at the end. So no photo counts for another one of the same food.
     *
     * Everything but other new food is stored in one write, and that follows one by one. All of
     * them store which photos they came from, and photos saved before are left out, even if they
     * mean something else now. So saving can be repeated after it was interrupted. What is gone is
     * logged as in [checkFoods].
     */
    suspend fun savePhotos(photos: List<ConfirmedPhoto>, at: Instant, isTracked: Boolean) =
        keepRunning {
            val saved = savedPhotos(photos.map { it.id })
            val unsaved = photos.filterNot { it.id in saved }
            val dishes = unsaved.dishes()
            val new = unsaved.filterIsInstance<ConfirmedPhoto.New>() - dishes.toSet()
            val others = unsaved - new.toSet()
            if (others.isNotEmpty())
                saveChecks(
                    at,
                    isTracked,
                    eatenBefore = others.filterIsInstance<ConfirmedPhoto.Eaten>().map { it.entry },
                    alongside = others.map { markSaved(it.id) },
                    dishes = dishes.map { it.toNewFood() },
                ) { batches, meals, now ->
                    checkPhotos(others, batches, meals, now, TimeZone.currentSystemDefault())
                }

            new.forEach {
                addBatches(
                    listOf(it.toNewFood()),
                    it.stashId,
                    at,
                    alongside = listOf(markSaved(it.id)),
                )
            }
        }

    private fun ConfirmedPhoto.New.toNewFood() = NewFood(BatchId(), purchase, stashId)

    /** Which photos with these [ids] are saved. Saving them again changes nothing. */
    suspend fun savedPhotos(ids: List<FoodDiaryEntryId>): Set<FoodDiaryEntryId> =
        ids.filter { eventStore.load<ScalePhotoEvent>(scalePhotoStream(it)).any() }.toSet()

    private fun markSaved(id: FoodDiaryEntryId) =
        scalePhotoDecider.forStream(scalePhotoStream(id), MarkPhotoSaved(id))

    /** The food left in any stash, assumed food first and then oldest first. */
    suspend fun foodsInStashes(): List<FoodSnapshotId> {
        val assumed = observeUsePlans().first().keys
        return stashService
            .observeBatches()
            .first()
            .sortedByDescending { it.id in assumed }
            .map { it.snapshot.id }
    }

    /**
     * Logs the assumed portions of old days as diary entries, all in one write. Can be repeated.
     * The entries do not follow later changes to the food, because only the user changes old days.
     *
     * Does nothing while there is no profile or meal plan, because no food is assumed then.
     */
    suspend fun logOldDays(at: Instant) {
        if (accountService.observeAssumedFoodProfile().first() == null) return
        if (mealPlanService.observe().first() == null) return

        saveChecks(at, isTracked = false, changePlan = ::markOldDaysLogged) { batches, meals, now ->
            logOldDays(batches, meals, now.date)
        }
    }

    private suspend fun saveChecks(
        at: Instant,
        isTracked: Boolean,
        changePlan: (CheckResult, at: Instant, TimeZone) -> UsePlanCommand = ::startAgain,
        eatenBefore: List<NewDiaryEntry> = emptyList(),
        alongside: List<StreamCommand> = emptyList(),
        dishes: List<NewFood> = emptyList(),
        check: (List<AssumedBatch>, AssumedMeals, now: LocalDateTime) -> List<CheckResult>,
    ) = keepRunning {
        val profileId = checkNotNull(accountService.observeAssumedFoodProfile().first())
        val mealPlan = checkNotNull(mealPlanService.observe().first())
        val timeZone = TimeZone.currentSystemDefault()

        val newBatches = dishes.map { (id, purchase, stashId) ->
            BatchCommand.Add(id, stashId ?: StashId(), purchase.food, addedAt = at)
        }

        stashService.checkBatches(foodDiaryService::creationOf, eatenBefore, newBatches) {
            batches,
            added ->
            val meals = AssumedMeals(mealPlan, loadHabits().otherFoodMealIn(mealPlan))
            val takenOut = added.usedInDishes.mapValues { (id, weight) -> takeOut(id, at, weight) }
            val assumed = batches.map { batch ->
                val before = batch.toAssumedBatch { stream -> eventStore.load(stream) }
                takenOut[batch.id]?.let { before.after(it) } ?: before
            }
            val checked = check(assumed, meals, at.toLocalDateTime(timeZone))
            val changedPlans =
                checked
                    .filter { it.startsNewSpread && it.left > negligibleWeight }
                    .associate { it.batch.id to changePlan(it, at, timeZone) }
            BatchChecksToStore(
                checks = checked.map { it.toBatchCheck(profileId, timeZone, isTracked) },
                alongside =
                    alongside +
                        plan(dishes, added, at) +
                        // A new spread no longer counts what was taken out before it.
                        (takenOut + changedPlans).map { (id, command) ->
                            usePlanDecider.forStream(usePlanStream(id), command)
                        },
            )
        }
    }

    /** The earlier plans of the batch no longer count. Skipped meals that are not over stay so. */
    private fun startAgain(checked: CheckResult, at: Instant, timeZone: TimeZone) =
        UsePlanCommand.Restart(checked.batch.id, at, timeZone, checked.loggedMealId)

    /** The plans stay, because starting again would change the portions of the recent days. */
    private fun markOldDaysLogged(checked: CheckResult, at: Instant, timeZone: TimeZone) =
        UsePlanCommand.LogOldDays(
            checked.batch.id,
            before = firstRecentDay(at.toLocalDateTime(timeZone).date),
        )

    suspend fun forgetFood(food: FoodSnapshotId.Tracked) =
        store(eatingHabitsDecider.forStream(HABITS_STREAM, EatingHabitsCommand.Forget(food)))

    /** Sends food without suited meals to an all-day meal, or by time of day when it is null. */
    suspend fun chooseOtherFoodMeal(mealId: MealId?) = keepRunning {
        val command = EatingHabitsCommand.ChooseOtherFoodMeal(mealId)
        store(eatingHabitsDecider.forStream(HABITS_STREAM, command))
    }

    fun observeHabits(): Flow<EatingHabits> =
        eventStore.observe<EatingHabitsEvent>(HABITS_STREAM).map { it.toEatingHabits() }

    /** Observes the assumed portions of a day. Only one profile has any. */
    fun observePortions(profileId: ProfileId, date: LocalDate): Flow<List<AssumedPortion>> =
        combine(
                observeAssumedBatches(),
                observeHabits(),
                mealPlanService.observe(),
                accountService.observeAssumedFoodProfile(),
            ) { batches, habits, mealPlan, assumedFoodProfileId ->
                if (mealPlan == null || assumedFoodProfileId != profileId) emptyList()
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
                            batch.toAssumedBatch { stream -> eventsByStream[stream].orEmpty() }
                        }
                        .filter { it.usePlans.isNotEmpty() }
                }
                .distinctUntilChanged()
        }

    private inline fun Batch.toAssumedBatch(eventsOf: (stream: String) -> Iterable<DomainEvent>) =
        AssumedBatch(
            batch = this,
            usePlans = eventsOf(usePlanStream(id)).filterIsInstance<UsePlanEvent>().toUsePlans(),
            skips = eventsOf(skipStream(id)).filterIsInstance<SkipEvent>().toSkips(),
        )

    private fun setPlan(id: BatchId, addedAt: Instant, at: Instant, choice: UseChoice) =
        usePlanDecider.forStream(
            usePlanStream(id),
            UsePlanCommand.SetPlan(id, addedAt, at, TimeZone.currentSystemDefault(), choice),
        )

    private fun remember(choices: List<Pair<FoodSnapshotId, UseChoice>>) =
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

    private fun scalePhotoStream(id: FoodDiaryEntryId) = "ScalePhoto-${id.id}"

    private companion object {
        private const val HABITS_STREAM = "EatingHabits"
    }
}
