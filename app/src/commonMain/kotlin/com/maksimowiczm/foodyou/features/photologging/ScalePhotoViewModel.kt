package com.maksimowiczm.foodyou.features.photologging

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.capabilities.foodtoadd.scannedFoodId
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.TrackedFoodSnapshot
import com.maksimowiczm.foodyou.common.fold
import com.maksimowiczm.foodyou.common.getOrNull
import com.maksimowiczm.foodyou.common.onError
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import com.maksimowiczm.foodyou.mealplan.domain.mealAt
import com.maksimowiczm.foodyou.photologging.application.ScalePhotoReader
import com.maksimowiczm.foodyou.photologging.domain.LooseFoodMatch
import com.maksimowiczm.foodyou.photologging.domain.RecognisedFood
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import com.maksimowiczm.foodyou.photologging.domain.fitsRoughly
import com.maksimowiczm.foodyou.photologging.domain.toListedFood
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.application.createDiaryEntry
import com.maksimowiczm.foodyou.stash.domain.StashSource
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

internal sealed interface ScalePhotoUiEvent {
    data object Saved : ScalePhotoUiEvent

    data object FoodUnavailable : ScalePhotoUiEvent

    /** No food database has the loose food. */
    data object FoodNotFound : ScalePhotoUiEvent

    data class FoodSearchFailed(val error: Exception) : ScalePhotoUiEvent
}

/** Logs food from one scale photo. Nothing is saved before [save]. */
internal class ScalePhotoViewModel(
    private val photoReader: ScalePhotoReader,
    private val loadListedFoods: suspend () -> List<FoodToAdd>,
    private val loadFood: suspend (FoodSnapshotId.Tracked) -> RemoteData<FoodToAdd>,
    private val findUserProduct: suspend (barcode: String) -> FoodSnapshotId.UserProduct?,
    private val findLooseFood: suspend (name: String) -> Result<List<LooseFoodMatch>, Exception>,
    private val foodDiaryService: FoodDiaryService,
    private val stashService: StashService,
    mealPlanService: MealPlanService,
    appProfileManager: AppProfileManager,
    private val now: () -> LocalDateTime,
) : ViewModel() {
    /**
     * @property food the food to log, null when not known yet.
     * @property amount in grams, or in millilitres for a liquid: a millilitre counts as a gram.
     */
    private data class OpenPhoto(
        val photo: ByteArray,
        val dateTime: LocalDateTime,
        val reading: PhotoReading = PhotoReading.InProgress,
        val food: FoodToAdd? = null,
        val isFoodUnsure: Boolean = false,
        val isLoadingFood: Boolean = false,
        val looseFoodMatches: List<LooseFoodMatch> = emptyList(),
        val amount: Double? = null,
        val mealId: MealId? = null,
        val stashSource: StashSource? = null,
    ) {
        /** A stash source chosen for another food says nothing about this one. */
        fun withFood(food: FoodToAdd, isUnsure: Boolean) =
            copy(
                food = food,
                isFoodUnsure = isUnsure,
                stashSource = stashSource.takeIf { food.snapshot.id == this.food?.snapshot?.id },
            )
    }

    private data class PickedFood(val id: FoodSnapshotId.Tracked, val isUnsure: Boolean = false)

    // Loaded while the user aims the camera, so that the photo does not wait for it.
    private val listedFoods = viewModelScope.async { loadListedFoods() }

    private val openPhoto = MutableStateFlow<OpenPhoto?>(null)

    /** Null before the photo is taken. */
    val uiState =
        combine(
                openPhoto,
                mealPlanService.observe().filterNotNull(),
                appProfileManager.observeAppProfileId().filterNotNull(),
            ) { photo, mealPlan, profileId ->
                photo?.toUiState(mealPlan, profileId)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue = null,
            )

    private val eventChannel = Channel<ScalePhotoUiEvent>()
    val uiEvents = eventChannel.receiveAsFlow()

    private var pickJob: Job? = null
    private var isSaving = false

    private fun OpenPhoto.toUiState(mealPlan: MealPlan, profileId: ProfileId) =
        ScalePhotoUiState(
            photo = photo,
            reading = reading,
            food = food,
            isFoodUnsure = isFoodUnsure,
            isLoadingFood = isLoadingFood,
            looseFoodMatches = looseFoodMatches,
            amount = amount,
            profileId = profileId,
            meals = mealPlan.meals,
            selectedMeal =
                mealPlan.meals.find { it.id == mealId } ?: mealPlan.mealAt(dateTime.time),
            dateTime = dateTime,
            chosenStashSource = stashSource,
        )

    fun openPhoto(photo: ByteArray) {
        openPhoto.value = OpenPhoto(photo, now())
        readPhoto()
    }

    /** Sends the photo again and keeps what the user has filled in until there is an answer. */
    fun readPhoto() {
        val photo = openPhoto.value?.photo ?: return
        openPhoto.update { it?.copy(reading = PhotoReading.InProgress) }

        viewModelScope.launch {
            val foods = listedFoods.await()
            val listed = foods.mapNotNull {
                (it.snapshot.snapshot as? TrackedFoodSnapshot)?.toListedFood()
            }
            val result = photoReader.read(photo, listed)
            openPhoto.update { open ->
                result.fold(
                    onSuccess = { open?.filledInFrom(it, foods) },
                    onError = { open?.copy(reading = PhotoReading.Failed(it)) },
                )
            }
            val food = result.getOrNull()?.food
            if (food is RecognisedFood.Loose) pickLooseFood(food.name)
        }
    }

    /** What the photo does not tell keeps what the user filled in. */
    private fun OpenPhoto.filledInFrom(
        recognition: Recognition,
        foods: List<FoodToAdd>,
    ): OpenPhoto {
        val read =
            copy(
                reading = PhotoReading.Done(recognition),
                amount = recognition.weight?.grams ?: amount,
            )
        val listed = recognition.food as? RecognisedFood.Listed ?: return read
        return read.withFood(foods.first { it.snapshot.id == listed.id }, listed.isUnsure)
    }

    fun pickFood(id: FoodSnapshotId.Tracked) = pick { Ok(PickedFood(id)) }

    /** Picks the food with this [barcode], the user's own product first. */
    fun pickScanned(barcode: String) = pick {
        if (barcode.all(Char::isDigit)) Ok(PickedFood(scannedFoodId(barcode, findUserProduct)))
        else Err(ScalePhotoUiEvent.FoodUnavailable)
    }

    /** Picks the best match for the English [name] and keeps the others to choose from. */
    private fun pickLooseFood(name: String) = pick {
        findLooseFood(name)
            .fold(
                onSuccess = { matches ->
                    openPhoto.update { it?.copy(looseFoodMatches = matches) }
                    matches.firstOrNull()?.let { Ok(PickedFood(it.id, it.fitsRoughly(name))) }
                        ?: Err(ScalePhotoUiEvent.FoodNotFound)
                },
                onError = { Err(ScalePhotoUiEvent.FoodSearchFailed(it)) },
            )
    }

    /**
     * Keeps the food as it is when [findFood] or loading the food fails, and tells the user why.
     */
    private fun pick(findFood: suspend () -> Result<PickedFood, ScalePhotoUiEvent>) {
        pickJob?.cancel()
        openPhoto.update { it?.copy(isLoadingFood = true) }
        pickJob = viewModelScope.launch {
            val picked =
                findFood()
                    .fold(
                        onSuccess = { (id, isUnsure) ->
                            loadFood(id).getOrNull()?.let { Ok(it to isUnsure) }
                                ?: Err(ScalePhotoUiEvent.FoodUnavailable)
                        },
                        onError = { Err(it) },
                    )
            openPhoto.update { open ->
                val loaded = open?.copy(isLoadingFood = false)
                picked.fold(
                    onSuccess = { (food, isUnsure) -> loaded?.withFood(food, isUnsure) },
                    onError = { loaded },
                )
            }
            val _ = picked.onError { eventChannel.send(it) }
        }
    }

    fun changeAmount(amount: Double?) = openPhoto.update {
        it?.copy(amount = amount)
    }

    fun selectMeal(mealId: MealId) = openPhoto.update { it?.copy(mealId = mealId) }

    fun selectDateTime(dateTime: LocalDateTime) = openPhoto.update {
        it?.copy(dateTime = dateTime)
    }

    fun chooseStashSource(source: StashSource?) = openPhoto.update {
        it?.copy(stashSource = source)
    }

    /** Logs the food as eaten. It follows later changes to the food if [isTracked]. */
    fun save(isTracked: Boolean) {
        val state = uiState.value ?: return
        val food = state.foodToSave ?: return
        // A second tap must not log the food again.
        if (isSaving) return
        isSaving = true

        val command =
            FoodDiaryEntryCommand.Create(
                id = FoodDiaryEntryId(),
                profileIds = setOf(state.profileId),
                snapshot = if (isTracked) food else food.anonymize(),
                mealId = state.selectedMeal.id,
                entryTimestamp = state.dateTime.toInstant(TimeZone.currentSystemDefault()),
            )
        viewModelScope.launch {
            createDiaryEntry(command, state.chosenStashSource, foodDiaryService, stashService)
            eventChannel.send(ScalePhotoUiEvent.Saved)
        }
    }
}
