package com.maksimowiczm.foodyou.features.stash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.capabilities.fooddetails.QuantityInput
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.food.type
import com.maksimowiczm.foodyou.features.diary.DiaryDateTimePicker
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.shared.ui.form.rememberFormField
import com.maksimowiczm.foodyou.shared.ui.form.validateDouble
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.QuantityFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import com.maksimowiczm.foodyou.stash.domain.goneWhenLeft
import foodyou.app.generated.resources.*
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.stringResource

/** Asks what is really left in a batch, and why when it is less. */
@Composable
internal fun CorrectAmountDialog(
    state: BatchDialogUiState,
    reason: CorrectionReason,
    onDismissRequest: () -> Unit,
    onSelectReason: (CorrectionReason) -> Unit,
    onSelectMeal: (MealId) -> Unit,
    onSelectDateTime: (LocalDateTime) -> Unit,
    onSave: (FoodSnapshotQuantity) -> Unit,
) {
    val batch = state.batch
    val invalidNumber = stringResource(Res.string.error_invalid_number)
    val negativeNumber = stringResource(Res.string.error_value_cannot_be_negative)
    var prefilled by rememberSaveable { mutableStateOf(batch.shownAmountLeft) }
    val formField =
        rememberFormField(defaultValue = prefilled) {
            validateDouble {
                constrain(invalidNumber) { it != null }
                constrain(negativeNumber) { it == null || it >= 0 }
            }
        }
    val text = batch.amountText(formField.textFieldState.text.toString(), prefilled)
    LaunchedEffect(batch.shownAmountLeft) {
        if (text != formField.textFieldState.text.toString())
            formField.textFieldState.setTextAndPlaceCursorAtEnd(text)
        prefilled = batch.shownAmountLeft
    }
    val amountLeft = batch.correctedAmountOrNull(text)
    val gone = amountLeft?.let(batch::goneWhenLeft)
    val save = { if (amountLeft != null) onSave(amountLeft) }
    val type = batch.amountLeft.toQuantity().type

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            FilledTonalButton(
                onClick = save,
                shapes = ButtonDefaults.shapes(),
                enabled = amountLeft != null,
            ) {
                Text(stringResource(Res.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
        title = { Text(stringResource(Res.string.headline_how_much_is_left)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(batch.snapshot.snapshot.headline(LocalFoodNameSelector.current))
                QuantityInput(
                    selectedType = type,
                    types = listOf(type),
                    formField = formField,
                    onSelectType = {},
                    onKeyboardAction = save,
                )
                if (gone != null) {
                    ReasonPicker(selected = reason, onSelect = onSelectReason)
                    if (reason == CorrectionReason.Eaten && state.isAssumed)
                        Text(
                            stringResource(
                                Res.string.description_added_to_past_meals,
                                gone.quantity.stringResource(),
                            )
                        )
                    else if (reason == CorrectionReason.Eaten)
                        EatenFood(gone, state, onSelectMeal, onSelectDateTime)
                }
            }
        },
    )
}

@Composable
private fun ReasonPicker(selected: CorrectionReason, onSelect: (CorrectionReason) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CorrectionReason.entries.forEach { reason ->
            FilterChip(
                selected = reason == selected,
                onClick = { onSelect(reason) },
                label = { Text(stringResource(reason.label)) },
            )
        }
    }
}

/** What is added to the diary, and when. [food] is null while the amount cannot be used. */
@Composable
internal fun EatenFood(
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
