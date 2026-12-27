package com.maksimowiczm.foodyou.features.photologging

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.capabilities.foodtoadd.scannedFoodId
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.TrackedFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.fold
import com.maksimowiczm.foodyou.common.getOrNull
import com.maksimowiczm.foodyou.common.onError
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import com.maksimowiczm.foodyou.mealplan.domain.mealAt
import com.maksimowiczm.foodyou.photologging.application.PhotoUpdateService
import com.maksimowiczm.foodyou.photologging.application.ScalePhotoReader
import com.maksimowiczm.foodyou.photologging.domain.LooseFoodMatch
import com.maksimowiczm.foodyou.photologging.domain.PhotoPurpose
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdate
import com.maksimowiczm.foodyou.photologging.domain.RecognisedFood
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import com.maksimowiczm.foodyou.photologging.domain.ScalePhotoStorage
import com.maksimowiczm.foodyou.photologging.domain.fitsRoughly
import com.maksimowiczm.foodyou.photologging.domain.toListedFood
import com.maksimowiczm.foodyou.stash.application.NewDiaryEntry
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.EntryStashes
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashSource
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.ConfirmedPhoto
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.assumedeating.UseChoice
import io.github.psm8.kcalibi.assumedeating.compare
import io.github.psm8.kcalibi.assumedeating.purposeAndStash
import io.github.psm8.kcalibi.packaging.PackagingWeight
import io.github.psm8.kcalibi.packaging.PackagingWeightService
import io.github.psm8.kcalibi.packaging.PackagingWeights
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal sealed interface ScalePhotoUiEvent {
    data object Saved : ScalePhotoUiEvent

    data object FoodUnavailable : ScalePhotoUiEvent

    /** A photo could not be stored or is gone, and has left the list. */
    data object PhotoLost : ScalePhotoUiEvent

    /** No food database has the loose food. */
    data object FoodNotFound : ScalePhotoUiEvent

    data class FoodSearchFailed(val error: Exception) : ScalePhotoUiEvent
}

/** Logs or checks the food on several scale photos at once. Nothing is saved before [save]. */
internal class ScalePhotoViewModel(
    private val photoReader: ScalePhotoReader,
    private val photoUpdates: PhotoUpdateService,
    private val photoStorage: ScalePhotoStorage,
    private val loadListedFoods: suspend () -> List<FoodToAdd>,
    private val loadFood: suspend (FoodSnapshotId.Tracked) -> RemoteData<FoodToAdd>,
    private val findUserProduct: suspend (barcode: String) -> FoodSnapshotId.UserProduct?,
    private val findLooseFood: suspend (name: String) -> Result<List<LooseFoodMatch>, Exception>,
    private val assumedEatingService: AssumedEatingService,
    packagingWeightService: PackagingWeightService,
    stashService: StashService,
    mealPlanService: MealPlanService,
    appProfileManager: AppProfileManager,
    private val savedStateHandle: SavedStateHandle,
    private val now: () -> LocalDateTime,
) : ViewModel() {
    /** @property packagingWeights the ones entered in this list, which are stored with it. */
    @Serializable
    private data class PhotoList(
        val dateTime: LocalDateTime,
        val mealId: MealId? = null,
        val photos: List<OpenPhoto> = emptyList(),
        val packagingWeights: List<PackagingWeight> = emptyList(),
    )

    /**
     * @property id the diary entry the photo can become. A list restored after it was saved has the
     *   same ones, so nothing is saved twice.
     * @property isStored whether the photo can be shown.
     * @property food the food in the photo, null when not known yet.
     * @property amount what the scale shows, in grams or, for a liquid, in millilitres: a
     *   millilitre counts as a gram.
     * @property purpose null when the user chose none.
     * @property stashId null when the user chose none.
     * @property purchase the food to add as new with how long it lasts, null while that is open.
     * @property isSubtractionChosen whether the user chose to subtract the packaging, null when the
     *   user did not choose.
     */
    @Serializable
    private data class OpenPhoto(
        val id: FoodDiaryEntryId,
        val isStored: Boolean = false,
        val reading: PhotoReading = PhotoReading.InProgress,
        val food: FoodToAdd? = null,
        val isFoodUnsure: Boolean = false,
        val isLoadingFood: Boolean = false,
        val looseFoodMatches: List<LooseFoodMatch> = emptyList(),
        val amount: Double? = null,
        val isAmountInvalid: Boolean = false,
        val isServingChosen: Boolean? = null,
        val stashSource: StashSource? = null,
        val purpose: PhotoPurpose? = null,
        val stashId: StashId? = null,
        val purchase: Purchase? = null,
        val isSubtractionChosen: Boolean? = null,
    ) {
        /** What was chosen for another amount says nothing about this one. */
        fun withAmount(amount: Double?, isInvalid: Boolean) =
            copy(
                amount = amount,
                isAmountInvalid = isInvalid,
                isServingChosen = isServingChosen.takeIf { amount == this.amount },
                isSubtractionChosen = isSubtractionChosen.takeIf { amount == this.amount },
            )

        /** What was chosen for another food says nothing about this one. */
        fun withFood(food: FoodToAdd, isUnsure: Boolean): OpenPhoto {
            val isSameFood = food.snapshot.id == this.food?.snapshot?.id
            return copy(
                food = food,
                isFoodUnsure = isUnsure,
                isServingChosen = isServingChosen.takeIf { isSameFood },
                stashSource = stashSource.takeIf { isSameFood },
                stashId = stashId.takeIf { isSameFood },
                purchase = purchase.takeIf { isSameFood },
                isSubtractionChosen = isSubtractionChosen.takeIf { isSameFood },
            )
        }

        fun withoutFood() =
            copy(
                food = null,
                stashSource = null,
                stashId = null,
                purchase = null,
                isSubtractionChosen = null,
            )
    }

    private data class PickedFood(val id: FoodSnapshotId.Tracked, val isUnsure: Boolean = false)

    // Loaded while the user aims the camera, so that the photo does not wait for it.
    private val listedFoods = viewModelScope.async { loadListedFoods() }

    /** Null without photos. Survives the system closing the app in the background. */
    private val photoList = MutableStateFlow(restoredPhotoList())

    private val readJobs = mutableMapOf<FoodDiaryEntryId, Job>()
    private val pickJobs = mutableMapOf<FoodDiaryEntryId, Job>()

    /** Deletes photos of a list that was never closed because the app was killed. */
    private val cleanUpJob = viewModelScope.launch {
        photoStorage.deleteAllExcept(openPhotos().map { it.id }.toSet())
    }

    /** True once the list is being saved or left. Its photos are deleted then. */
    private var isClosed = false

    /** Null before the first photo is taken. Stays as it is while the screen closes. */
    val uiState =
        combine(
                photoList,
                mealPlanService.observe().filterNotNull(),
                appProfileManager.observeAppProfileId().filterNotNull(),
                combine(stashService.observeStashes(), stashService.observeBatches(), ::Pair),
                packagingWeightService.observe(),
            ) { list, mealPlan, profileId, (stashes, batches), packagingWeights ->
                list
                    ?.toUiState(mealPlan, profileId, stashes, batches, packagingWeights)
                    ?.comparedWith(EntryStashes(stashes, batches, released = emptySet()))
            }
            // The list compared with what it changed itself would show other meanings.
            .filter { !isClosed }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue = null,
            )

    private val eventChannel = Channel<ScalePhotoUiEvent>()
    val uiEvents = eventChannel.receiveAsFlow()

    private val keepPhotoListJob =
        photoList
            .onEach { savedStateHandle[PHOTO_LIST_KEY] = Json.encodeToString(it) }
            .launchIn(viewModelScope)

    init {
        val restored = openPhotos().map { it.id }
        viewModelScope.launch { assumedEatingService.restoreSavedFood(restored) }
        openPhotos().filter { it.reading == PhotoReading.InProgress }.forEach { readPhoto(it.id) }
    }

    private fun restoredPhotoList(): PhotoList? {
        val saved = savedStateHandle.get<String>(PHOTO_LIST_KEY) ?: return null
        val list = Json.decodeFromString<PhotoList?>(saved)
        return list?.copy(
            photos =
                list.photos.map {
                    // Which food was loading is not known any more, only that it was not this one.
                    if (it.isLoadingFood) it.withoutFood().copy(isLoadingFood = false) else it
                }
        )
    }

    private suspend fun PhotoList.toUiState(
        mealPlan: MealPlan,
        profileId: ProfileId,
        stashes: List<Stash>,
        batches: List<Batch>,
        packagingWeights: PackagingWeights,
    ): PhotoListUiState {
        val saved = assumedEatingService.savedPhotos(photos.map { it.id })
        return PhotoListUiState(
            photos =
                photos.map {
                    ScalePhotoUiState(
                        id = it.id,
                        photo = photoStorage.resolve(it.id).takeIf { _ -> it.isStored },
                        reading = it.reading,
                        food = it.food,
                        isFoodUnsure = it.isFoodUnsure,
                        isLoadingFood = it.isLoadingFood,
                        looseFoodMatches = it.looseFoodMatches,
                        amount = it.amount,
                        isAmountInvalid = it.isAmountInvalid,
                        isServingChosen = it.isServingChosen,
                        chosenStashSource = it.stashSource,
                        purposeAndStash =
                            it.food?.let { food ->
                                purposeAndStash(
                                    food.snapshot.id,
                                    it.purpose,
                                    it.stashId,
                                    stashes,
                                    batches,
                                )
                            },
                        purchase = it.purchase,
                        isSaved = it.id in saved,
                        packagingWeight =
                            it.food?.let { food ->
                                packagingWeightOf(food.snapshot.id, packagingWeights)
                            },
                        isSubtractionChosen = it.isSubtractionChosen,
                    )
                },
            profileId = profileId,
            meals = mealPlan.meals,
            selectedMeal =
                mealPlan.meals.find { it.id == mealId } ?: mealPlan.mealAt(dateTime.time),
            dateTime = dateTime,
        )
    }

    private fun PhotoList.packagingWeightOf(
        food: FoodSnapshotId,
        stored: PackagingWeights,
    ): Weight? {
        val entered = packagingWeights.find { it.food == food }
        return if (entered == null) stored.of(food) else entered.weight
    }

    private fun openPhotos(): List<OpenPhoto> = photoList.value?.photos.orEmpty()

    private fun update(id: FoodDiaryEntryId, change: (OpenPhoto) -> OpenPhoto) =
        photoList.update { list ->
            list?.copy(photos = list.photos.map { if (it.id == id) change(it) else it })
        }

    /** Adds the photo to the list and reads it while the next one is taken. */
    fun addPhoto(photo: ByteArray) {
        val id = FoodDiaryEntryId()
        // Before it is stored, so that the list cannot be saved without it.
        photoList.update {
            val list = it ?: PhotoList(now())
            list.copy(photos = list.photos + OpenPhoto(id))
        }
        read(id) {
            cleanUpJob.join()
            photoStorage.save(id, photo)
            photo
        }
    }

    /** Sends the photo again and keeps what the user has filled in until there is an answer. */
    fun readPhoto(id: FoodDiaryEntryId) {
        if (isClosed) return
        update(id) { it.copy(reading = PhotoReading.InProgress) }
        read(id) { photoStorage.load(id) }
    }

    private fun read(id: FoodDiaryEntryId, open: suspend () -> ByteArray) {
        readJobs[id] = viewModelScope.launch {
            val photo =
                try {
                    open()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Such as a full disk, or a file that is gone when the list is restored.
                    Logger.e(e) { "Could not store or load a scale photo" }
                    reportLost(id)
                    return@launch
                }
            update(id) { it.copy(isStored = true) }

            val foods = listedFoods.await()
            val listed = foods.mapNotNull {
                (it.snapshot.snapshot as? TrackedFoodSnapshot)?.toListedFood()
            }
            val result = photoReader.read(photo, listed)
            update(id) { open ->
                result.fold(
                    onSuccess = { open.filledInFrom(it, foods) },
                    onError = { open.copy(reading = PhotoReading.Failed(it)) },
                )
            }
            val food = result.getOrNull()?.food
            if (food is RecognisedFood.Loose) pickLooseFood(id, food.name)
        }
    }

    private fun reportLost(id: FoodDiaryEntryId) {
        removePhoto(id)
        viewModelScope.launch { eventChannel.send(ScalePhotoUiEvent.PhotoLost) }
    }

    /** What the photo does not tell keeps what the user filled in. */
    private fun OpenPhoto.filledInFrom(
        recognition: Recognition,
        foods: List<FoodToAdd>,
    ): OpenPhoto {
        val answered = copy(reading = PhotoReading.Done(recognition))
        val read =
            recognition.weight?.let { answered.withAmount(it.grams, isInvalid = false) } ?: answered
        val listed = recognition.food as? RecognisedFood.Listed ?: return read
        return read.withFood(foods.first { it.snapshot.id == listed.id }, listed.isUnsure)
    }

    fun removePhoto(id: FoodDiaryEntryId) {
        pickJobs.remove(id)?.cancel()
        photoList.update { list ->
            list?.copy(photos = list.photos.filterNot { it.id == id })?.takeIf {
                it.photos.isNotEmpty()
            }
        }
        viewModelScope.launch {
            // It could still be storing or loading the photo.
            readJobs.remove(id)?.cancelAndJoin()
            photoStorage.delete(id)
        }
    }

    fun pickFood(id: FoodDiaryEntryId, foodId: FoodSnapshotId.Tracked) =
        pick(id) {
            Ok(PickedFood(foodId))
        }

    /** Picks the food with this [barcode], the user's own product first. */
    fun pickScanned(id: FoodDiaryEntryId, barcode: String) =
        pick(id) {
            if (barcode.all(Char::isDigit)) Ok(PickedFood(scannedFoodId(barcode, findUserProduct)))
            else Err(ScalePhotoUiEvent.FoodUnavailable)
        }

    /** Picks the best match for the English [name] and keeps the others to choose from. */
    private fun pickLooseFood(id: FoodDiaryEntryId, name: String) =
        pick(id) {
            findLooseFood(name)
                .fold(
                    onSuccess = { matches ->
                        update(id) { it.copy(looseFoodMatches = matches) }
                        matches.firstOrNull()?.let { Ok(PickedFood(it.id, it.fitsRoughly(name))) }
                            ?: Err(ScalePhotoUiEvent.FoodNotFound)
                    },
                    onError = { Err(ScalePhotoUiEvent.FoodSearchFailed(it)) },
                )
        }

    /**
     * Keeps the food as it is when [findFood] or loading the food fails, and tells the user why.
     */
    private fun pick(
        id: FoodDiaryEntryId,
        findFood: suspend () -> Result<PickedFood, ScalePhotoUiEvent>,
    ) {
        pickJobs[id]?.cancel()
        update(id) { it.copy(isLoadingFood = true) }
        pickJobs[id] = viewModelScope.launch {
            val picked =
                findFood()
                    .fold(
                        onSuccess = { (foodId, isUnsure) ->
                            loadFood(foodId).getOrNull()?.let { Ok(it to isUnsure) }
                                ?: Err(ScalePhotoUiEvent.FoodUnavailable)
                        },
                        onError = { Err(it) },
                    )
            update(id) { open ->
                val loaded = open.copy(isLoadingFood = false)
                picked.fold(
                    onSuccess = { (food, isUnsure) -> loaded.withFood(food, isUnsure) },
                    onError = { loaded },
                )
            }
            val _ = picked.onError { eventChannel.send(it) }
        }
    }

    fun changeAmount(id: FoodDiaryEntryId, text: String) {
        val amount = text.toDoubleOrNull()
        update(id) {
            it.withAmount(amount, isInvalid = amount == null && text.isNotBlank())
        }
    }

    /** Logs a recipe as whole servings, or else by its weight. */
    fun chooseServing(id: FoodDiaryEntryId, isServing: Boolean) =
        update(id) {
            it.copy(isServingChosen = isServing)
        }

    /** Subtracts the packaging of this photo, or uses the weight as it is. */
    fun chooseSubtraction(id: FoodDiaryEntryId, isSubtracted: Boolean) =
        update(id) {
            it.copy(isSubtractionChosen = isSubtracted)
        }

    /**
     * Enters what the empty pack of the food on this photo weighs, null when it has none. It counts
     * for every photo of that food and is stored with the list.
     */
    fun enterPackagingWeight(id: FoodDiaryEntryId, weight: Weight?) = photoList.update { list ->
        val photo = list?.photos?.find { it.id == id }
        val food = photo?.food?.snapshot?.id as? FoodSnapshotId.Tracked ?: return@update list
        val others = list.packagingWeights.filterNot { it.food == food }
        list.copy(packagingWeights = others + PackagingWeight(food, weight))
    }

    fun chooseStashSource(id: FoodDiaryEntryId, source: StashSource?) =
        update(id) {
            it.copy(stashSource = source)
        }

    fun choosePurpose(id: FoodDiaryEntryId, purpose: PhotoPurpose) =
        update(id) {
            it.copy(purpose = purpose)
        }

    /** Chooses where the food is checked, or where new food goes. */
    fun chooseStash(id: FoodDiaryEntryId, stashId: StashId) =
        update(id) {
            it.copy(stashId = stashId)
        }

    /** Says how long new food lasts. Null while an answer is missing. */
    fun setPurchase(id: FoodDiaryEntryId, purchase: Purchase?) =
        update(id) {
            // Changing the amount must not forget what the user chose before.
            val before = it.purchase?.choice ?: UseChoice()
            it.copy(purchase = purchase?.run { copy(choice = choice.or(before)) })
        }

    fun selectMeal(mealId: MealId) = photoList.update { it?.copy(mealId = mealId) }

    fun selectDateTime(dateTime: LocalDateTime) = photoList.update {
        it?.copy(dateTime = dateTime)
    }

    /** Saves every photo as what it means. Logged food follows later changes if [isTracked]. */
    fun save(isTracked: Boolean) {
        val state = uiState.value ?: return
        if (!state.canSave) return
        // A second tap must not confirm the photos again or leave one more screen.
        if (isClosed) return
        isClosed = true

        val photos = state.confirmedPhotos(isTracked)
        val packagingWeights =
            state.photos
                .filterNot { it.isSaved }
                .mapNotNull {
                    it.toPackagingWeight()
                }
        val confirmations = state.photos.mapNotNull { it.toConfirmation() }
        viewModelScope.launch {
            // Leaving the screen must not keep the server from learning what was logged.
            withContext(NonCancellable) {
                assumedEatingService.savePhotos(
                    photos,
                    now().toInstant(),
                    isTracked,
                    packagingWeights,
                )
                photoUpdates.add(confirmations)
                close()
            }
            eventChannel.send(ScalePhotoUiEvent.Saved)
        }
    }

    /** Compares what is on the scale with the [stashes], as far as the list is filled in. */
    private fun PhotoListUiState.comparedWith(stashes: EntryStashes): PhotoListUiState {
        val confirmed = confirmedPhotos(isTracked = true)
        return copy(
            photos =
                photos.map { photo ->
                    val (purpose, _, stash) = photo.purposeAndStash ?: return@map photo
                    val food = photo.food
                    val isCompared =
                        purpose == PhotoPurpose.Left || purpose == PhotoPurpose.ThrownAway
                    if (!isCompared || stash == null || food == null) return@map photo
                    photo.copy(
                        comparison =
                            stashes.compare(
                                stash.id,
                                food.snapshot.id,
                                purpose,
                                confirmed,
                                TimeZone.currentSystemDefault(),
                            )
                    )
                }
        )
    }

    /** The complete photos that are not saved yet. */
    private fun PhotoListUiState.confirmedPhotos(isTracked: Boolean): List<ConfirmedPhoto> =
        photos.filter { it.isComplete && !it.isSaved }.map { it.toConfirmedPhoto(this, isTracked) }

    /** Only for a complete photo. */
    private fun ScalePhotoUiState.toConfirmedPhoto(
        list: PhotoListUiState,
        isTracked: Boolean,
    ): ConfirmedPhoto {
        val food = checkNotNull(foodToSave)
        val (purpose, _, stash) = checkNotNull(purposeAndStash)
        return when (purpose) {
            PhotoPurpose.Eaten ->
                ConfirmedPhoto.Eaten(
                    NewDiaryEntry(
                        FoodDiaryEntryCommand.Create(
                            id = id,
                            profileIds = setOf(list.profileId),
                            snapshot = if (isTracked) food else food.anonymize(),
                            mealId = list.selectedMeal.id,
                            entryTimestamp = list.dateTime.toInstant(),
                        ),
                        chosenStashSource,
                    )
                )
            PhotoPurpose.Left -> ConfirmedPhoto.Left(id, checkNotNull(stash).id, food)
            PhotoPurpose.ThrownAway -> ConfirmedPhoto.ThrownAway(id, checkNotNull(stash).id, food)
            PhotoPurpose.New -> ConfirmedPhoto.New(id, stash?.id, checkNotNull(purchase))
        }
    }

    private fun ScalePhotoUiState.toPackagingWeight(): PackagingWeight? =
        (food?.snapshot?.id as? FoodSnapshotId.Tracked)?.let {
            PackagingWeight(it, packagingWeight)
        }

    private fun LocalDateTime.toInstant() = toInstant(TimeZone.currentSystemDefault())

    /** Null for a photo the server has not read, because it does not know that photo. */
    private fun ScalePhotoUiState.toConfirmation(): PhotoUpdate.Confirm? {
        val read = reading as? PhotoReading.Done ?: return null
        val food = foodToSave ?: return null
        return PhotoUpdate.Confirm(
            photoId = read.recognition.photoId,
            foodId = food.id as? FoodSnapshotId.Tracked ?: return null,
            weight = food.quantity.absoluteQuantity.forceWeight(),
            diaryEntryId = id.takeIf { isEaten },
            purpose = purposeAndStash?.purpose ?: return null,
        )
    }

    /** Drops the list without logging anything. Does nothing once it is saved. */
    fun leave() {
        if (isClosed) return
        isClosed = true
        viewModelScope.launch { withContext(NonCancellable) { close() } }
    }

    /** The screen still shows the list while it disappears, but it is not restored any more. */
    private suspend fun close() {
        keepPhotoListJob.cancelAndJoin()
        val _ = savedStateHandle.remove<String>(PHOTO_LIST_KEY)
        readJobs.values.toList().forEach { it.cancelAndJoin() }
        photoStorage.deleteAllExcept(emptySet())
    }

    private companion object {
        const val PHOTO_LIST_KEY = "photo_list"
    }
}
