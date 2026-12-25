package com.maksimowiczm.foodyou.features.stash

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import com.maksimowiczm.foodyou.common.domain.food.AvailableQuantityTypesService
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.QuantitySuggestionsCalculator
import com.maksimowiczm.foodyou.features.diary.rememberIsTracked
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import com.maksimowiczm.foodyou.stash.domain.hasLessThan
import foodyou.app.generated.resources.*
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.stringResource

/** Asks how much of a batch was eaten and when. */
@Composable
internal fun EatDialog(
    state: CorrectAmountUiState,
    onDismissRequest: () -> Unit,
    onSelectMeal: (MealId) -> Unit,
    onSelectDateTime: (LocalDateTime) -> Unit,
    onEat: (food: MeasuredFoodSnapshot, isTracked: Boolean) -> Unit,
) {
    val batch = state.batch
    val servingQuantity = batch.snapshot.quantity.servingQuantity
    val packageQuantity = batch.snapshot.quantity.packageQuantity
    // The choice made on the form of a new diary entry.
    val isTracked by rememberIsTracked()

    FoodAmountDialog(
        title = batch.snapshot.snapshot.headline(LocalFoodNameSelector.current),
        confirmLabel = stringResource(Res.string.action_eat),
        food = batch.snapshot.snapshot,
        servingQuantity = servingQuantity,
        packageQuantity = packageQuantity,
        types =
            AvailableQuantityTypesService.getAvailableTypes(
                isLiquid = batch.isLiquid,
                servingQuantity = servingQuantity,
                packageQuantity = packageQuantity,
            ),
        suggestions =
            QuantitySuggestionsCalculator.getSuggestions(
                isLiquid = batch.isLiquid,
                servingQuantity = servingQuantity,
                packageQuantity = packageQuantity,
            ),
        initialQuantity = batch.amountToEat(),
        onDismissRequest = onDismissRequest,
        onConfirm = { onEat(it, isTracked) },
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
