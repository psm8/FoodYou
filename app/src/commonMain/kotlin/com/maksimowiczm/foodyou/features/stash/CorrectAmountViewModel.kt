package com.maksimowiczm.foodyou.features.stash

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlan
import com.maksimowiczm.foodyou.mealplan.domain.mealAt
import com.maksimowiczm.foodyou.stash.application.StashService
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

/** Why an amount went down. [correction] is null when the food goes to the diary instead. */
enum class LoweredReason(val label: StringResource, val correction: StashCorrectionReason?) {
    Eaten(Res.string.neutral_eaten, null),
    ThrownAway(Res.string.neutral_thrown_away, StashCorrectionReason.ThrownAway),
    WrongCount(Res.string.neutral_wrong_count, StashCorrectionReason.WrongCount),
}

/**
 * @property firstDate the day the batch was added. Food eaten before it would not be taken from the
 *   batch, so no earlier day can be chosen.
 * @property diary null when the app has no meal or no profile to log food for.
 */
@Immutable
data class CorrectAmountUiState(
    val batch: Batch,
    val reason: LoweredReason,
    val dateTime: LocalDateTime,
    val firstDate: LocalDate,
    val diary: DiaryChoice?,
)

@Immutable
data class DiaryChoice(val profileId: ProfileId, val meals: List<Meal>, val selectedMeal: Meal)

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
        val reason: LoweredReason = LoweredReason.Eaten,
        val mealId: MealId? = null,
    )

    private val correction = MutableStateFlow<Correction?>(null)

    /** Null when no batch is open. */
    val uiState =
        combine(
                correction,
                stashService.observeBatches(),
                mealPlanService.observe(),
                appProfileManager.observeAppProfileId(),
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

    private fun Correction.toUiState(
        batch: Batch,
        mealPlan: MealPlan?,
        profileId: ProfileId?,
    ): CorrectAmountUiState {
        val firstDate = batch.addedAt.toLocalDateTime(TimeZone.currentSystemDefault()).date
        val meals = mealPlan?.meals.orEmpty()
        val meal = meals.find { it.id == mealId } ?: mealPlan?.mealAt(dateTime.time)
        return CorrectAmountUiState(
            batch = batch,
            reason = reason,
            dateTime = LocalDateTime(maxOf(dateTime.date, firstDate), dateTime.time),
            firstDate = firstDate,
            diary =
                if (profileId == null || meal == null) null
                else DiaryChoice(profileId, meals, meal),
        )
    }

    fun open(batchId: BatchId) {
        correction.value = Correction(batchId, now())
    }

    fun close() {
        correction.value = null
    }

    fun selectReason(reason: LoweredReason) = correction.update { it?.copy(reason = reason) }

    fun selectMeal(mealId: MealId) = correction.update { it?.copy(mealId = mealId) }

    fun selectDateTime(dateTime: LocalDateTime) = correction.update {
        it?.copy(dateTime = dateTime)
    }

    fun save(amountLeft: FoodSnapshotQuantity) {
        val state = uiState.value ?: return
        // Closes at once, so a second tap cannot log the food again.
        if (correction.getAndUpdate { null } == null) return

        viewModelScope.launch {
            // Leaving the screen must not store the source without the diary entry.
            withContext(NonCancellable) {
                val gone = state.batch.goneWhenLeft(amountLeft)
                if (gone != null && state.reason == LoweredReason.Eaten) logEaten(gone, state)
                else
                    stashService.correctAmount(
                        id = state.batch.id,
                        amountLeft = amountLeft,
                        reason = if (gone == null) null else state.reason.correction,
                    )
            }
        }
    }

    /**
     * Lowers the batch only through the diary entry. If the app is killed before the stash follows
     * the entry, the food is in the diary and the batch still holds the old amount.
     */
    private suspend fun logEaten(food: MeasuredFoodSnapshot, state: CorrectAmountUiState) {
        val diary = state.diary ?: return
        val entry =
            FoodDiaryEntry(
                id = FoodDiaryEntryId(),
                profileIds = setOf(diary.profileId),
                snapshot = food,
                timestamp = state.dateTime.toInstant(TimeZone.currentSystemDefault()),
                mealId = diary.selectedMeal.id,
            )
        stashService.chooseSource(entry, StashSource.FromBatch(state.batch.id))
        foodDiaryService.handle(
            id = entry.id,
            command =
                FoodDiaryEntryCommand.Create(
                    id = entry.id,
                    profileIds = entry.profileIds,
                    snapshot = entry.snapshot,
                    mealId = diary.selectedMeal.id,
                    entryTimestamp = entry.timestamp,
                ),
        )
    }
}
