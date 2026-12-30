package com.maksimowiczm.foodyou.features.stash

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.capabilities.foodtoadd.scannedFoodId
import com.maksimowiczm.foodyou.capabilities.foodtoadd.takingIngredients
import com.maksimowiczm.foodyou.capabilities.foodtoadd.toNewFood
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.getOrNull
import com.maksimowiczm.foodyou.shared.ui.saveable.savedState
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashId
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.ChosenPlan
import io.github.psm8.kcalibi.assumedeating.EatingHabits
import io.github.psm8.kcalibi.assumedeating.Purchase
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The food whose amount is being set. [index] is its place in the foods to add, null when new. */
@Serializable internal data class OpenFood(val index: Int?, val food: FoodToAdd)

internal sealed interface AddFoodsUiEvent {
    data object Saved : AddFoodsUiEvent

    data object Unavailable : AddFoodsUiEvent
}

internal class AddFoodsViewModel(
    stashService: StashService,
    private val assumedEatingService: AssumedEatingService,
    private val loadFood: suspend (FoodSnapshotId.Tracked) -> RemoteData<FoodToAdd>,
    private val findUserProduct: suspend (barcode: String) -> FoodSnapshotId.UserProduct?,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    val stashes =
        stashService
            .observeStashes()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue = null,
            )

    val foods: StateFlow<List<FoodToAdd>>
        field =
            savedState(savedStateHandle, FOODS_KEY, emptyList<FoodToAdd>()).apply {
                // A list stored by an older version of the app has none.
                update { foods -> foods.map { it.copy(batchId = it.batchId ?: BatchId()) } }
            }

    val openFood: StateFlow<OpenFood?>
        field = savedState<OpenFood?>(savedStateHandle, OPEN_FOOD_KEY, null)

    val isSaving: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val eventChannel = Channel<AddFoodsUiEvent>()
    val uiEvents = eventChannel.receiveAsFlow()

    private var loadJob: Job? = null

    fun open(id: FoodSnapshotId.Tracked) = load {
        val food = loadFood(id).getOrNull()
        if (food == null) eventChannel.send(AddFoodsUiEvent.Unavailable)
        else openFood.value = OpenFood(index = null, food = food)
    }

    /**
     * Opens the food with this [barcode], the user's own product first. Does nothing when there is
     * none, because the search shows what it found.
     */
    fun openScanned(barcode: String) {
        // The camera can report a code again after the first report opened the food.
        if (openFood.value != null) return
        if (!barcode.all(Char::isDigit)) return

        load {
            when (val loaded = loadFood(scannedFoodId(barcode, findUserProduct))) {
                is RemoteData.Success ->
                    openFood.value = OpenFood(index = null, food = loaded.value)
                is RemoteData.Error -> eventChannel.send(AddFoodsUiEvent.Unavailable)
                is RemoteData.Loading,
                RemoteData.NotFound -> Unit
            }
        }
    }

    fun openAdded(index: Int) {
        loadJob?.cancel()
        openFood.value = OpenFood(index = index, food = foods.value[index])
    }

    /** Closes the open food, and stops one that is still loading from opening later. */
    fun close() {
        loadJob?.cancel()
        openFood.value = null
    }

    /**
     * Puts the open food into the foods to add as in [purchase]. What its choice leaves open stays
     * as it was chosen before.
     */
    fun confirm(purchase: Purchase) {
        val (index, food) = openFood.value ?: return
        val confirmed =
            food.copy(
                snapshot = purchase.food,
                chosenPlan = purchase.choice.or(food.chosenPlan),
                lastChoice = purchase.lastChoice,
                takesIngredients = purchase.takesIngredients,
                batchId = food.batchId ?: BatchId(),
            )
        foods.update {
            if (index == null) it + confirmed
            else it.toMutableList().apply { this[index] = confirmed }
        }
        close()
    }

    /**
     * What applies to the [open] food so far. A new food follows the foods already added, and an
     * added one keeps what it showed, whatever happens to the others.
     */
    fun lastChoice(open: OpenFood, habits: EatingHabits): ChosenPlan {
        val (index, food) = open
        if (index != null) return food.chosenPlan.or(food.lastChoice)
        return foods.value
            .fold(habits) { earlier, added ->
                earlier.choosing(added.snapshot.id, added.chosenPlan)
            }
            .choiceFor(food.snapshot.id)
    }

    /** The dishes that take their ingredients out before the [open] food does. */
    fun cookedBefore(open: OpenFood): List<MeasuredFoodSnapshot> =
        foods.value.take(open.index ?: foods.value.size).takingIngredients()

    fun remove(index: Int) = foods.update { it.filterIndexed { i, _ -> i != index } }

    fun save(stashId: StashId?) {
        if (!isSaving.compareAndSet(expect = false, update = true)) return
        loadJob?.cancel()

        viewModelScope.launch {
            assumedEatingService.addFoods(
                foods = foods.value.map { it.toNewFood(stashId) },
                addedAt = Clock.System.now(),
            )
            foods.value = emptyList()
            eventChannel.send(AddFoodsUiEvent.Saved)
        }
    }

    private fun load(block: suspend () -> Unit) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch { block() }
    }

    private companion object {
        private const val FOODS_KEY = "foods_to_add"
        private const val OPEN_FOOD_KEY = "open_food"
    }
}
