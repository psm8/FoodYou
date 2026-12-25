package com.maksimowiczm.foodyou.features.stash

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.StashId
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/** The food whose amount is being set. [index] is its place on the list, null for a new food. */
internal data class OpenFood(val index: Int?, val food: FoodToAdd)

internal sealed interface AddFoodsUiEvent {
    data object Saved : AddFoodsUiEvent

    data class Unavailable(val id: FoodSnapshotId.Tracked) : AddFoodsUiEvent
}

internal class AddFoodsViewModel(
    private val stashService: StashService,
    private val loadFood: suspend (FoodSnapshotId.Tracked) -> FoodToAdd?,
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

    // Saved as text, so that the list also survives the system closing the app in the background.
    private val foodsJson = savedStateHandle.getMutableStateFlow(FOODS_KEY, "[]")
    val foods: StateFlow<List<FoodToAdd>> =
        foodsJson
            .map(::decode)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = decode(foodsJson.value),
            )

    val openFood: StateFlow<OpenFood?>
        field = MutableStateFlow(null)

    val isSaving: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val eventChannel = Channel<AddFoodsUiEvent>()
    val uiEvents = eventChannel.receiveAsFlow()

    private var loadJob: Job? = null

    fun open(id: FoodSnapshotId.Tracked) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val food = loadFood(id)
            if (food == null) eventChannel.send(AddFoodsUiEvent.Unavailable(id))
            else openFood.value = OpenFood(index = null, food = food)
        }
    }

    fun openListed(index: Int) {
        openFood.value = OpenFood(index = index, food = foods.value[index])
    }

    fun close() {
        openFood.value = null
    }

    /** Puts the open food on the list with the amount in [snapshot]. */
    fun confirm(snapshot: MeasuredFoodSnapshot) {
        val (index, food) = openFood.value ?: return
        val confirmed = food.copy(snapshot = snapshot)
        update {
            if (index == null) it + confirmed
            else it.toMutableList().apply { this[index] = confirmed }
        }
        close()
    }

    fun remove(index: Int) = update { it.filterIndexed { i, _ -> i != index } }

    fun save(stashId: StashId?) {
        if (!isSaving.compareAndSet(expect = false, update = true)) return

        viewModelScope.launch {
            stashService.addFoods(
                snapshots = decode(foodsJson.value).map { it.snapshot },
                stashId = stashId,
                addedAt = Clock.System.now(),
            )
            // A list restored after saving would be added a second time.
            update { emptyList() }
            eventChannel.send(AddFoodsUiEvent.Saved)
        }
    }

    private fun update(transform: (List<FoodToAdd>) -> List<FoodToAdd>) {
        foodsJson.value = Json.encodeToString(transform(decode(foodsJson.value)))
    }

    private fun decode(json: String): List<FoodToAdd> = Json.decodeFromString(json)

    private companion object {
        private const val FOODS_KEY = "foods_to_add"
    }
}
