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
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

/**
 * @property isEating whether the user logs food from the batch instead of correcting it.
 * @property firstDate the day the batch was added. Food eaten before it would not be taken from the
 *   batch, so no earlier day can be chosen.
 */
@Immutable
data class CorrectAmountUiState(
    val batch: Batch,
    val isEating: Boolean,
    val reason: CorrectionReason,
    val profileId: ProfileId,
    val meals: List<Meal>,
    val selectedMeal: Meal,
    val dateTime: LocalDateTime,
    val firstDate: LocalDate,
)

class CorrectAmountViewModel(
    private val stashService: StashService,
    private val foodDiaryService: FoodDiaryService,
    mealPlanService: MealPlanService,
    appProfileManager: AppProfileManager,
    private val now: () -> LocalDateTime,
) : ViewModel() {
    private data class Correction(
        val batchId: BatchId,
        val dateTime: LocalDateTime,
        val isEating: Boolean = false,
        val reason: CorrectionReason = CorrectionReason.Eaten,
        val mealId: MealId? = null,
    )

    private val correction = MutableStateFlow<Correction?>(null)

    /** Null when no batch is open. */
    val uiState =
        combine(
                correction,
                stashService.observeBatches(),
                mealPlanService.observe().filterNotNull(),
                appProfileManager.observeAppProfileId().filterNotNull(),
            ) { correction, batches, mealPlan, profileId ->
                val batch = batches.find { it.id == correction?.batchId }
                if (correction == null || batch == null) null
                else correction.toUiState(batch, mealPlan, profileId)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue = null,
            )

    private fun Correction.toUiState(batch: Batch, mealPlan: MealPlan, profileId: ProfileId) =
        CorrectAmountUiState(
            batch = batch,
            isEating = isEating,
            reason = reason,
            profileId = profileId,
            meals = mealPlan.meals,
            selectedMeal =
                mealPlan.meals.find { it.id == mealId } ?: mealPlan.mealAt(dateTime.time),
            dateTime = dateTime,
            firstDate = batch.addedAt.toLocalDateTime(TimeZone.currentSystemDefault()).date,
        )

    fun open(batchId: BatchId) {
        correction.value = Correction(batchId, now())
    }

    fun openToEat(batchId: BatchId) {
        correction.value = Correction(batchId, now(), isEating = true)
    }

    fun close() {
        correction.value = null
    }

    fun selectReason(reason: CorrectionReason) = correction.update { it?.copy(reason = reason) }

    fun selectMeal(mealId: MealId) = correction.update { it?.copy(mealId = mealId) }

    fun selectDateTime(dateTime: LocalDateTime) = correction.update {
        it?.copy(dateTime = dateTime)
    }

    fun save(amountLeft: FoodSnapshotQuantity) {
        val state = uiState.value ?: return
        // Closes at once, so a second tap cannot log the food again.
        if (correction.getAndUpdate { null } == null) return

        val gone = state.batch.goneWhenLeft(amountLeft)
        // A raise asked for no reason. This one counts only if the batch has gained food meanwhile.
        val reason = if (gone == null) StashCorrectionReason.WrongCount else state.reason.stored
        viewModelScope.launch {
            if (reason != null) {
                // The dialog is closed already, so leaving the screen must not drop the correction.
                withContext(NonCancellable) {
                    stashService.correctAmount(state.batch.id, amountLeft, reason)
                }
            } else if (gone != null) {
                logEaten(gone, state)
            }
        }
    }

    /** Logs [food] from the open batch. It follows later changes to the food if [isTracked]. */
    fun eat(food: MeasuredFoodSnapshot, isTracked: Boolean) {
        val state = uiState.value ?: return
        // Closes at once, so a second tap cannot log the food again.
        if (correction.getAndUpdate { null } == null) return

        val eaten = state.batch.eatenFood(food)
        viewModelScope.launch { logEaten(if (isTracked) eaten else eaten.anonymize(), state) }
    }

    /**
     * If the app is killed before the stash follows the entry, the food is in the diary and the
     * batch still holds the old amount.
     */
    private suspend fun logEaten(food: MeasuredFoodSnapshot, state: CorrectAmountUiState) {
        val command =
            FoodDiaryEntryCommand.Create(
                id = FoodDiaryEntryId(),
                profileIds = setOf(state.profileId),
                snapshot = food,
                mealId = state.selectedMeal.id,
                entryTimestamp = state.dateTime.toInstant(TimeZone.currentSystemDefault()),
            )
        val source = StashSource.FromBatch(state.batch.id)
        createDiaryEntry(command, source, foodDiaryService, stashService)
    }
}
