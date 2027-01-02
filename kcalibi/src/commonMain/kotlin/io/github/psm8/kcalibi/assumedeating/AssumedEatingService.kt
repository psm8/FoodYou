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
import io.github.psm8.kcalibi.packaging.PackagingWeight
import io.github.psm8.kcalibi.packaging.storePackagingWeights
import io.github.psm8.kcalibi.stash.application.BatchChecksToStore
import io.github.psm8.kcalibi.stash.application.NewBatch
import io.github.psm8.kcalibi.stash.application.NewDiaryEntry
import io.github.psm8.kcalibi.stash.application.StashService
import io.github.psm8.kcalibi.stash.domain.Batch
import io.github.psm8.kcalibi.stash.domain.BatchId
import io.github.psm8.kcalibi.stash.domain.StashId
import io.github.psm8.kcalibi.stash.domain.negligibleWeight
import kotlin.time.Instant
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
 * @property takesIngredients whether the ingredients of a dish leave the stashes, as far as there
 *   are any.
 */
@Serializable
data class Purchase(
    val food: MeasuredFoodSnapshot,
    val choice: ChosenPlan = ChosenPlan(),
    val lastChoice: ChosenPlan,
    val takesIngredients: Boolean = false,
)

/** A [purchase] with the [id] its batch gets, so that adding it can be repeated. */
data class NewFood(val id: BatchId, val purchase: Purchase, val stashId: StashId?)

private fun NewFood.toNewBatch() = NewBatch(id, purchase.food, stashId, purchase.takesIngredients)

class AssumedEatingService(
    private val eventStore: EventStore,
    private val eventNotifier: EventNotifier,
    private val stashService: StashService,
    private val mealPlanService: MealPlanService,
    private val accountService: AccountService,
    private val foodDiaryService: FoodDiaryService,
) {
    /**
     * Adds [foods] like [StashService.addFoods] and assumes them eaten. The batches, their use
     * plans and the choices to remember are stored in one write: a batch left without a plan would
     * get one only later, from that day on and without what the user chose. So is what dishes take
     * out of the stashes. A food added before is left out.
     *
     * [alongside] is stored in the same write, but not when all [foods] were added before.
     */
    suspend fun addFoods(
        foods: List<NewFood>,
        addedAt: Instant,
        alongside: List<StreamCommand> = emptyList(),
    ) = keepRunning {
        stashService.addFoods(foods.map { it.toNewBatch() }, addedAt) { added ->
            plan(foods.filter { it.id in added.ids }, addedAt) +
                added.usedInDishes.map { (id, weight) ->
                    usePlanDecider.forStream(usePlanStream(id), useInDish(id, addedAt, weight))
                } +
                alongside
        }
    }

    /** The use plans of the [planned] foods, and what to remember of them. */
    private fun plan(planned: List<NewFood>, at: Instant): List<StreamCommand> {
        if (planned.isEmpty()) return emptyList()
        return planned.map { (id, purchase) ->
            setPlan(id, addedAt = at, at = at, purchase.choice.or(purchase.lastChoice))
        } + remember(planned.map { it.purchase.food.id to it.purchase.choice })
    }

    private fun useInDish(id: BatchId, at: Instant, weight: Weight) =
        UsePlanCommand.UseInDish(id, at, TimeZone.currentSystemDefault(), weight)

    /**
     * Changes the use plan of a batch and remembers the [choice] for the food. What the user did
     * not choose stays as it is, in the plan and in what is remembered.
     *
     * Does nothing when the batch was used up meanwhile, because no food is left to spread.
     */
    suspend fun changeUsePlan(id: BatchId, choice: ChosenPlan, at: Instant) = keepRunning {
        val batch = stashService.observeBatches().first().find { it.id == id }
        if (batch != null)
            store(
                setPlan(id, batch.addedAt, at, choice),
                remember(listOf(batch.snapshot.id to choice)),
            )
    }

    /**
     * Gives food without a use plan one that starts at [at]: what was last chosen for the food, or
     * else a week. The week is not remembered, because the user did not choose it. Can be repeated.
     *
     * Each check of the user does this first. Otherwise a plan made later would not know which meal
     * the check logged food for, and that meal would get more.
     *
     * Does nothing while there is no profile or meal plan, because no food is assumed then.
     */
    suspend fun planFoodWithoutUsePlan(at: Instant) = keepRunning {
        if (canAssumeFood()) {
            val habits = loadHabits()
            val plans =
                stashService
                    .observeBatches()
                    .first()
                    .filter { eventStore.load<UsePlanEvent>(usePlanStream(it.id)).none() }
                    .map {
                        val choice =
                            habits.choiceFor(it.snapshot.id).or(ChosenPlan(unplannedUsePeriod))
                        setPlan(it.id, it.addedAt, at, choice)
                    }
            if (plans.isNotEmpty()) store(*plans.toTypedArray())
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
     * Saves leftover checks of several foods, each checked once. After missing use plans were
     * stored, all of the checks are stored in one write or, when that fails, none. Can be repeated:
     * what was logged is not gone any more. A food that was used up meanwhile is left out, because
     * its food is logged already.
     *
     * The [newFoods] are added in the same write and are no leftovers. Dishes among them take their
     * ingredients out before the rest is compared: what is in a dish was not eaten.
     *
     * Everything is logged for the first profile. It follows later changes to the food if
     * [isTracked], except on settled days.
     */
    suspend fun checkFoods(
        checks: List<FoodCheck>,
        at: Instant,
        isTracked: Boolean,
        newFoods: List<NewFood> = emptyList(),
    ) = keepRunning {
        planFoodWithoutUsePlan(at)
        saveChecks(at, isTracked, newFoods = newFoods) { batches, meals, now ->
            checks.flatMap { (stashId, food, left, isThrownAway) ->
                val ofFood = batches.filter {
                    it.batch.isOf(stashId, food)
                }
                checkLeftovers(ofFood, left, isThrownAway, meals, now)
            }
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
    ) = keepRunning {
        planFoodWithoutUsePlan(at)
        saveChecks(at, isTracked) { batches, meals, now ->
            val batch = batches.filter { it.batch.id == id }
            checkLeftovers(batch, FoodLeft.Amount(left), isThrownAway, meals, now)
        }
    }

    /**
     * Saves scale photos in any order. New dishes take their ingredients out of the stash first and
     * then food eaten in a chosen meal, then the rest is compared with what is left. New food is
     * never part of that. So no photo counts for another one of the same food.
     *
     * After missing use plans were stored, everything is stored in one write, also which photos it
     * came from and the [packagingWeights] entered with them. Photos saved before are left out,
     * even if they mean something else now. So saving can be repeated after it was interrupted.
     * What is gone is logged as in [checkFoods].
     */
    suspend fun savePhotos(
        photos: List<ConfirmedPhoto>,
        at: Instant,
        isTracked: Boolean,
        packagingWeights: List<PackagingWeight>,
    ) = keepRunning {
        val saved = savedPhotos(photos.map { it.id })
        val unsaved = photos.filterNot { it.id in saved }
        if (unsaved.isNotEmpty()) {
            planFoodWithoutUsePlan(at)
            saveChecks(
                at,
                isTracked,
                eatenBefore = unsaved.filterIsInstance<ConfirmedPhoto.Eaten>().map { it.entry },
                alongside =
                    unsaved.map { markSaved(it.id) } + storePackagingWeights(packagingWeights),
                newFoods =
                    unsaved.filterIsInstance<ConfirmedPhoto.New>().map {
                        NewFood(newBatchId(it.id), it.purchase, it.stashId)
                    },
            ) { batches, meals, now ->
                checkPhotos(unsaved, batches, meals, now, TimeZone.currentSystemDefault())
            }
        }
    }

    /** The batch that new food on the photo with this [id] becomes. */
    private fun newBatchId(id: FoodDiaryEntryId) = BatchId(id.id)

    /**
     * Brings new food of the photos with these [ids] into the stash list, for when the app was
     * killed right after it was saved. Call it when a list of photos is restored: the saved ones
     * are not saved again.
     */
    suspend fun restoreSavedFood(ids: List<FoodDiaryEntryId>) = keepRunning {
        stashService.restoreBatches(ids.map(::newBatchId))
    }

    /** Which photos with these [ids] are saved. Saving them again changes nothing. */
    suspend fun savedPhotos(ids: List<FoodDiaryEntryId>): Set<FoodDiaryEntryId> =
        ids.filter { eventStore.load<ScalePhotoEvent>(scalePhotoStream(it)).any() }.toSet()

    private fun markSaved(id: FoodDiaryEntryId) =
        scalePhotoDecider.forStream(scalePhotoStream(id), MarkPhotoSaved(id))

    /**
     * Logs the assumed portions of settled days as diary entries, all in one write. Can be
     * repeated. The entries do not follow later changes to the food, because only the user changes
     * settled days.
     *
     * Does nothing while there is no profile or meal plan, because no food is assumed then.
     */
    suspend fun logSettledDays(at: Instant) {
        if (!canAssumeFood()) return

        saveChecks(at, isTracked = false, changePlan = ::markSettledDaysLogged) {
            batches,
            meals,
            now ->
            logSettledDays(batches, meals, now.date)
        }
    }

    private suspend fun canAssumeFood(): Boolean =
        accountService.observeAssumedFoodProfile().first() != null &&
            mealPlanService.observe().first() != null

    private suspend fun saveChecks(
        at: Instant,
        isTracked: Boolean,
        changePlan: (CheckResult, at: Instant, TimeZone) -> UsePlanCommand = ::startAgain,
        eatenBefore: List<NewDiaryEntry> = emptyList(),
        alongside: List<StreamCommand> = emptyList(),
        newFoods: List<NewFood> = emptyList(),
        check: (List<AssumedBatch>, AssumedMeals, now: LocalDateTime) -> List<CheckResult>,
    ) = keepRunning {
        val profileId = checkNotNull(accountService.observeAssumedFoodProfile().first())
        val mealPlan = checkNotNull(mealPlanService.observe().first())
        val timeZone = TimeZone.currentSystemDefault()

        val newBatches = newFoods.map { it.toNewBatch() }
        stashService.checkBatches(foodDiaryService::creationOf, eatenBefore, newBatches, at) {
            batches,
            added ->
            val meals = AssumedMeals(mealPlan, loadHabits().otherFoodMealIn(mealPlan))
            val usedInDishes =
                added.usedInDishes.mapValues { (id, weight) -> useInDish(id, at, weight) }
            val assumed = batches.map { batch ->
                val before = batch.toAssumedBatch { stream -> eventStore.load(stream) }
                usedInDishes[batch.id]?.let { before.after(it) } ?: before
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
                        plan(newFoods.filter { it.id in added.ids }, at) +
                        // A new spread no longer counts what dishes used before it.
                        (usedInDishes + changedPlans).map { (id, command) ->
                            usePlanDecider.forStream(usePlanStream(id), command)
                        },
            )
        }
    }

    /** The earlier plans of the batch no longer count. Skipped meals that are not over stay so. */
    private fun startAgain(checked: CheckResult, at: Instant, timeZone: TimeZone) =
        UsePlanCommand.Restart(checked.batch.id, at, timeZone, checked.loggedMealId)

    /** The plans stay, because starting again would change the portions of the recent days. */
    private fun markSettledDaysLogged(checked: CheckResult, at: Instant, timeZone: TimeZone) =
        UsePlanCommand.LogSettledDays(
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

    /**
     * Observes the current use plans. A batch can miss one until [planFoodWithoutUsePlan] has run.
     */
    fun observeUsePlans(): Flow<Map<BatchId, UsePlan>> =
        observeAssumedBatches().map { batches ->
            batches.associate { it.batch.id to it.usePlans.last() }
        }

    /** The batches with food left that have a use plan. */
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

    private fun scalePhotoStream(id: FoodDiaryEntryId) = "ScalePhoto-${id.id}"

    private companion object {
        private const val HABITS_STREAM = "EatingHabits"
    }
}
