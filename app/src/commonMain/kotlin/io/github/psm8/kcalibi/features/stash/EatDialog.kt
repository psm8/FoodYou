package io.github.psm8.kcalibi.features.stash

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.features.diary.DiaryDateTimePicker
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.QuantityFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.stash.domain.hasLessThan
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.stringResource

/** Asks how much of a batch was eaten and when. */
@Composable
internal fun EatDialog(
    state: BatchDialogUiState,
    onDismissRequest: () -> Unit,
    onSelectMeal: (MealId) -> Unit,
    onSelectDateTime: (LocalDateTime) -> Unit,
    onEat: (MeasuredFoodSnapshot) -> Unit,
) {
    val batch = state.batch

    FoodAmountDialog(
        title = batch.snapshot.snapshot.headline(LocalFoodNameSelector.current),
        confirmLabel = stringResource(Res.string.action_eat),
        food = batch.snapshot,
        isLiquid = batch.isLiquid,
        initialQuantity = batch.amountToEat(),
        onDismissRequest = onDismissRequest,
        onConfirm = onEat,
        moreInput = { food ->
            val eaten = food?.let(batch::eatenFood)
            if (eaten != null && batch.hasLessThan(eaten.quantity))
                Text(
                    text = stringResource(Res.string.warning_stash_has_less),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            EatenFood(eaten, state, onSelectMeal, onSelectDateTime)
        },
    )
}

/** What is added to the diary, and when. [food] is null while the amount cannot be used. */
@Composable
private fun EatenFood(
    food: MeasuredFoodSnapshot?,
    state: BatchDialogUiState,
    onSelectMeal: (MealId) -> Unit,
    onSelectDateTime: (LocalDateTime) -> Unit,
) {
    if (food != null)
        Text(stringResource(Res.string.description_added_to_diary, food.quantity.stringResource()))
    DiaryDateTimePicker(
        meals = state.meals,
        selectedMeal = state.selectedMeal,
        selectedDateTime = state.dateTime,
        onMealChange = { onSelectMeal(it.id) },
        onDateChange = { onSelectDateTime(LocalDateTime(it, state.dateTime.time)) },
        onTimeChange = { onSelectDateTime(LocalDateTime(state.dateTime.date, it)) },
        firstDate = state.firstDate,
    )
}
