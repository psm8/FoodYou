package com.maksimowiczm.foodyou.features.stash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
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
    state: CorrectAmountUiState,
    onDismissRequest: () -> Unit,
    onSelectReason: (LoweredReason) -> Unit,
    onSelectMeal: (MealId) -> Unit,
    onSelectDateTime: (LocalDateTime) -> Unit,
    onSave: (FoodSnapshotQuantity) -> Unit,
) {
    val batch = state.batch
    val invalidNumber = stringResource(Res.string.error_invalid_number)
    val negativeNumber = stringResource(Res.string.error_value_cannot_be_negative)
    val formField =
        rememberFormField(defaultValue = rememberSaveable { batch.shownAmountLeft }) {
            validateDouble {
                constrain(invalidNumber) { it != null }
                constrain(negativeNumber) { it == null || it >= 0 }
            }
        }
    val amountLeft = batch.correctedAmountOrNull(formField.textFieldState.text.toString())
    val gone = amountLeft?.let(batch::goneWhenLeft)
    val canSave =
        amountLeft != null &&
            (gone == null || state.reason != LoweredReason.Eaten || state.diary != null)
    val save = { if (canSave) onSave(amountLeft) }
    val type = batch.amountLeft.toQuantity().type

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            FilledTonalButton(
                onClick = save,
                shapes = ButtonDefaults.shapes(),
                enabled = canSave,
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
                    ReasonPicker(selected = state.reason, onSelect = onSelectReason)
                    if (state.reason == LoweredReason.Eaten)
                        EatenFood(gone, state, onSelectMeal, onSelectDateTime)
                }
            }
        },
    )
}

@Composable
private fun ReasonPicker(selected: LoweredReason, onSelect: (LoweredReason) -> Unit) {
    Column(Modifier.selectableGroup()) {
        LoweredReason.entries.forEach { reason ->
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .selectable(
                            selected = reason == selected,
                            role = Role.RadioButton,
                            onClick = { onSelect(reason) },
                        ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = reason == selected, onClick = null)
                Text(stringResource(reason.label))
            }
        }
    }
}

@Composable
private fun EatenFood(
    food: MeasuredFoodSnapshot,
    state: CorrectAmountUiState,
    onSelectMeal: (MealId) -> Unit,
    onSelectDateTime: (LocalDateTime) -> Unit,
) {
    val diary = state.diary ?: return

    Text(stringResource(Res.string.description_added_to_diary, food.quantity.stringResource()))
    DiaryDateTimePicker(
        meals = diary.meals,
        selectedMeal = diary.selectedMeal,
        selectedDateTime = state.dateTime,
        onMealChange = { onSelectMeal(it.id) },
        onDateChange = { onSelectDateTime(LocalDateTime(it, state.dateTime.time)) },
        onTimeChange = { onSelectDateTime(LocalDateTime(state.dateTime.date, it)) },
        firstDate = state.firstDate,
    )
}
