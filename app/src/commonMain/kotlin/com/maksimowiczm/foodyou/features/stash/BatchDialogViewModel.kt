package com.maksimowiczm.foodyou.features.stash

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import com.maksimowiczm.foodyou.mealplan.domain.mealAt
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.application.createDiaryEntry
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashCorrectionReason
import com.maksimowiczm.foodyou.stash.domain.StashSource
import com.maksimowiczm.foodyou.stash.domain.goneWhenLeft
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.StringResource

/** [stored] is null for eaten food, which is logged and not corrected. */
enum class CorrectionReason(val label: StringResource, val stored: StashCorrectionReason?) {
    Eaten(Res.string.neutral_eaten, null),
    ThrownAway(Res.string.neutral_thrown_away, StashCorrectionReason.ThrownAway),
    WrongCount(Res.string.neutral_wrong_count, StashCorrectionReason.WrongCount),
}

/** What the user does with the open batch. */
sealed interface BatchDialogMode {
    data object Eating : BatchDialogMode

    data class Correcting(val reason: CorrectionReason) : BatchDialogMode
}

/**
 * @property firstDate the day the batch was added. Food eaten before it would not be taken from the
 *   batch, so no earlier day can be chosen.
 * @property isAssumed whether the batch has a use plan. What was eaten of it is then logged for the
 *   meals since the last check and not for [selectedMeal].
 */
@Immutable
data class BatchDialogUiState(
    val batch: Batch,
    val mode: BatchDialogMode,
    val profileId: ProfileId,
    val meals: List<Meal>,
    val selectedMeal: Meal,
    val dateTime: LocalDateTime,
    val firstDate: LocalDate,
    val isAssumed: Boolean,
)

class BatchDialogViewModel(
    private val stashService: StashService,
    private val foodDiaryService: FoodDiaryService,
    private val assumedEatingService: AssumedEatingService,
    mealPlanService: MealPlanService,
    appProfileManager: AppProfileManager,
    private val now: () -> LocalDateTime,
) : ViewModel() {
    private data class OpenBatch(
        val batchId: BatchId,
        val dateTime: LocalDateTime,
        val mode: BatchDialogMode,
        val mealId: MealId? = null,
    )

    private val openBatch = MutableStateFlow<OpenBatch?>(null)

    /** Null when no batch is open. */
    val uiState =
        combine(
                openBatch,
                stashService.observeBatches(),
                mealPlanService.observe().filterNotNull(),
                appProfileManager.observeAppProfileId().filterNotNull(),
                assumedEatingService.observeUsePlans(),
            ) { openBatch, batches, mealPlan, profileId, usePlans ->
                val batch = batches.find { it.id == openBatch?.batchId }
                if (openBatch == null || batch == null) null
                else openBatch.toUiState(batch, mealPlan, profileId, batch.id in usePlans)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue = null,
            )

    private fun OpenBatch.toUiState(
        batch: Batch,
        mealPlan: MealPlan,
        profileId: ProfileId,
        isAssumed: Boolean,
    ) =
        BatchDialogUiState(
            batch = batch,
            mode = mode,
            profileId = profileId,
            meals = mealPlan.meals,
            selectedMeal =
                mealPlan.meals.find { it.id == mealId } ?: mealPlan.mealAt(dateTime.time),
            dateTime = dateTime,
            firstDate = batch.addedAt.toLocalDateTime(TimeZone.currentSystemDefault()).date,
            isAssumed = isAssumed,
        )

    fun openToCorrect(batchId: BatchId) {
        openBatch.value =
            OpenBatch(batchId, now(), BatchDialogMode.Correcting(CorrectionReason.Eaten))
    }

    fun openToEat(batchId: BatchId) {
        openBatch.value = OpenBatch(batchId, now(), BatchDialogMode.Eating)
    }

    fun close() {
        openBatch.value = null
    }

    fun selectReason(reason: CorrectionReason) = openBatch.update {
        if (it?.mode is BatchDialogMode.Correcting)
            it.copy(mode = BatchDialogMode.Correcting(reason))
        else it
    }

    fun selectMeal(mealId: MealId) = openBatch.update { it?.copy(mealId = mealId) }

    fun selectDateTime(dateTime: LocalDateTime) = openBatch.update {
        it?.copy(dateTime = dateTime)
    }

    /** The logged food follows later changes to it if [isTracked]. */
    fun save(amountLeft: FoodSnapshotQuantity, isTracked: Boolean) {
        val state = uiState.value ?: return
        val mode = state.mode as? BatchDialogMode.Correcting ?: return
        if (!closeOnce()) return

        val gone = state.batch.goneWhenLeft(amountLeft)
        // A raise asked for no reason. This one counts only if the batch has gained food meanwhile.
        val reason = if (gone == null) CorrectionReason.WrongCount else mode.reason
        val storedReason = reason.stored
        viewModelScope.launch {
            if (state.isAssumed && reason != CorrectionReason.WrongCount) {
                assumedEatingService.checkBatch(
                    id = state.batch.id,
                    left = amountLeft,
                    isThrownAway = reason == CorrectionReason.ThrownAway,
                    // Not when the dialog was opened, because a meal can have ended since.
                    at = now().toInstant(TimeZone.currentSystemDefault()),
                    isTracked = isTracked,
                )
            } else if (storedReason != null) {
                stashService.correctAmount(state.batch.id, amountLeft, storedReason)
            } else if (gone != null) {
                logEaten(gone, isTracked, state)
            }
        }
    }

    /** Logs [food] from the open batch. It follows later changes to the food if [isTracked]. */
    fun eat(food: MeasuredFoodSnapshot, isTracked: Boolean) {
        val state = uiState.value ?: return
        if (!closeOnce()) return

        viewModelScope.launch { logEaten(state.batch.eatenFood(food), isTracked, state) }
    }

    /** False when the dialog is closed already, so a second tap cannot log the food again. */
    private fun closeOnce(): Boolean = openBatch.getAndUpdate { null } != null

    /**
     * If the app is killed before the stash follows the entry, the food is in the diary and the
     * batch still holds the old amount.
     */
    private suspend fun logEaten(
        food: MeasuredFoodSnapshot,
        isTracked: Boolean,
        state: BatchDialogUiState,
    ) {
        val command =
            FoodDiaryEntryCommand.Create(
                id = FoodDiaryEntryId(),
                profileIds = setOf(state.profileId),
                snapshot = if (isTracked) food else food.anonymize(),
                mealId = state.selectedMeal.id,
                entryTimestamp = state.dateTime.toInstant(TimeZone.currentSystemDefault()),
            )
        val source = StashSource.FromBatch(state.batch.id)
        createDiaryEntry(command, source, foodDiaryService, stashService)
    }
}
