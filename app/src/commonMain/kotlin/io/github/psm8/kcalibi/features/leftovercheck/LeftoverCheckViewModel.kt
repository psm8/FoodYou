package io.github.psm8.kcalibi.features.leftovercheck

import androidx.compose.runtime.*
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.sum
import com.maksimowiczm.foodyou.features.stash.isLiquid
import com.maksimowiczm.foodyou.features.stash.shownAmount
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.food
import com.maksimowiczm.foodyou.stash.domain.withWeight
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.EatingHabits
import io.github.psm8.kcalibi.assumedeating.FoodCheck
import io.github.psm8.kcalibi.assumedeating.FoodLeft
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.assumedeating.UseChoice
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the user said about a food in the list. */
@Serializable
internal sealed interface CheckAnswer {
    @Serializable data class Left(val left: FoodLeft, val isThrownAway: Boolean) : CheckAnswer

    /** Not a leftover but bought again. The [batchId] is fixed, so that it is added only once. */
    @Serializable data class New(val batchId: BatchId, val food: FoodToAdd) : CheckAnswer
}

/** All batches of a food in one stash, which are checked together. */
@Serializable internal data class CheckedFoodId(val stashId: StashId, val food: FoodSnapshotId)

@Serializable internal data class CheckedFood(val id: CheckedFoodId, val answer: CheckAnswer)

/**
 * @property food the food with everything the stash should have of it, in the unit of the newest
 *   batch.
 * @property answer null while the food is not checked.
 */
@Immutable
internal data class FoodToCheck(
    val id: CheckedFoodId,
    val food: MeasuredFoodSnapshot,
    val isLiquid: Boolean,
    val isAssumed: Boolean,
    val answer: CheckAnswer?,
)

/** @property checkedCount how many foods are checked, in all stashes. */
@Immutable
internal data class LeftoverCheckUiState(
    val stashes: List<Stash>,
    val stashId: StashId?,
    val foods: List<FoodToCheck>,
    val checkedCount: Int,
)

/** Checks the foods of the stashes in one list. Nothing is stored before [save]. */
internal class LeftoverCheckViewModel(
    stashService: StashService,
    private val assumedEatingService: AssumedEatingService,
    private val savedStateHandle: SavedStateHandle,
    private val now: () -> Instant,
) : ViewModel() {
    private val answers = savedState(ANSWERS_KEY, emptyList<CheckedFood>())
    private val chosenStashId = savedState<StashId?>(STASH_KEY, null)

    /** Null until the stashes are loaded. */
    val uiState: StateFlow<LeftoverCheckUiState?> =
        combine(
                stashService.observeStashes(),
                stashService.observeBatches(),
                assumedEatingService.observeUsePlans(),
                chosenStashId,
                answers,
            ) { stashes, batches, usePlans, chosenStashId, answers ->
                val stash = stashes.find { it.id == chosenStashId } ?: stashes.firstOrNull()
                LeftoverCheckUiState(
                    stashes = stashes,
                    stashId = stash?.id,
                    foods =
                        batches
                            .filter { it.stashId == stash?.id }
                            .groupBy { CheckedFoodId(it.stashId, it.snapshot.id.food) }
                            .map { (id, ofFood) ->
                                FoodToCheck(
                                    id = id,
                                    food = ofFood.together(),
                                    isLiquid = ofFood.last().isLiquid,
                                    isAssumed = ofFood.any { it.id in usePlans },
                                    answer = answers.find { it.id == id }?.answer,
                                )
                            }
                            .sortedByDescending { it.isAssumed },
                    checkedCount = answers.size,
                )
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue = null,
            )

    val isSaving: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val eventChannel = Channel<Unit>()
    val savedUiEvent = eventChannel.receiveAsFlow()

    fun selectStash(id: StashId) {
        chosenStashId.value = id
    }

    fun answer(id: CheckedFoodId, answer: CheckAnswer) = answers.update { answers ->
        answers.filterNot { it.id == id } + CheckedFood(id, answer)
    }

    /** Says that [left] is what remains of the [food]. */
    fun answerAmount(food: FoodToCheck, left: FoodSnapshotQuantity, isThrownAway: Boolean) {
        val everything = left.withWeight(food.food.quantity.absoluteQuantity.forceWeight())
        // Shown amounts are rounded, so an untouched one would otherwise count a crumb as eaten.
        val isEverything = everything.shownAmount == left.shownAmount
        answer(
            food.id,
            if (isEverything) CheckAnswer.Left(FoodLeft.Everything, isThrownAway = false)
            else CheckAnswer.Left(FoodLeft.Amount(left), isThrownAway),
        )
    }

    /** Says that the [purchase] is not a leftover of the [food] but was bought again. */
    fun answerNew(food: FoodToCheck, purchase: Purchase) {
        val before = food.answer as? CheckAnswer.New
        val added =
            FoodToAdd(
                snapshot = purchase.food,
                isLiquid = food.isLiquid,
                useChoice = purchase.choice.or(before?.food?.useChoice ?: UseChoice()),
                lastChoice = purchase.lastChoice,
            )
        answer(food.id, CheckAnswer.New(before?.batchId ?: BatchId(), added))
    }

    fun clearAnswer(id: CheckedFoodId) = answers.update { answers ->
        answers.filterNot { it.id == id }
    }

    /** How long the [food] lasts when it is added as new and the user changes nothing. */
    fun lastChoice(food: FoodToCheck, habits: EatingHabits): UseChoice {
        val before = (food.answer as? CheckAnswer.New)?.food
        return before?.useChoice?.or(before.lastChoice) ?: habits.choiceFor(food.food.id)
    }

    /**
     * Saves the checks in one write and then the new food in one write for each stash. Both can be
     * repeated, so a list that comes back after the app was closed in between can be saved again.
     *
     * The checks come first, because they would take new food for leftovers.
     */
    fun save(isTracked: Boolean) {
        if (!isSaving.compareAndSet(expect = false, update = true)) return

        viewModelScope.launch {
            withContext(NonCancellable) {
                val at = now()
                assumedEatingService.checkFoods(answers.value.toChecks(), at, isTracked)
                answers.value.newFoods().forEach { (stashId, foods) ->
                    assumedEatingService.addFoods(
                        purchases = foods.map { it.food.toPurchase() },
                        stashId = stashId,
                        addedAt = at,
                        ids = foods.map { it.batchId },
                    )
                }
                answers.value = emptyList()
            }
            eventChannel.send(Unit)
        }
    }

    /** State that survives the system closing the app in the background. */
    private inline fun <reified T> savedState(key: String, initial: T): MutableStateFlow<T> {
        val saved = savedStateHandle.get<String>(key)?.let { Json.decodeFromString<T>(it) }
        val state = MutableStateFlow(saved ?: initial)
        state.onEach { savedStateHandle[key] = Json.encodeToString(it) }.launchIn(viewModelScope)
        return state
    }

    private companion object {
        private const val ANSWERS_KEY = "checked_foods"
        private const val STASH_KEY = "checked_stash"
    }
}

private fun List<CheckedFood>.toChecks(): List<FoodCheck> = mapNotNull { (id, answer) ->
    (answer as? CheckAnswer.Left)?.let { (left, isThrownAway) ->
        FoodCheck(id.stashId, id.food, left, isThrownAway)
    }
}

private fun List<CheckedFood>.newFoods(): Map<StashId, List<CheckAnswer.New>> =
    groupBy({ it.id.stashId }, { it.answer as? CheckAnswer.New })
        .mapValues { (_, foods) -> foods.filterNotNull() }
        .filterValues { it.isNotEmpty() }

private fun FoodToAdd.toPurchase() = Purchase(snapshot, useChoice, lastChoice)

/** The newest batch with what is left in all of them. */
private fun List<Batch>.together(): MeasuredFoodSnapshot {
    val food = last().snapshot
    val left = map { it.amountLeft.absoluteQuantity.forceWeight() }.sum()
    return food.copy(quantity = food.quantity.withWeight(left))
}
