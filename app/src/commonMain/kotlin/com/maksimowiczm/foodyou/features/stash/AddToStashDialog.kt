package com.maksimowiczm.foodyou.features.stash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maksimowiczm.foodyou.capabilities.fooddetails.QuantityInput
import com.maksimowiczm.foodyou.capabilities.fooddetails.QuantitySuggestions
import com.maksimowiczm.foodyou.capabilities.fooddetails.rememberQuantityFormField
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantityUpdateService
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.Quantity
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
import com.maksimowiczm.foodyou.common.domain.food.amount
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.food.type
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.shared.ui.extension.LaunchedCollectWithLifecycle
import com.maksimowiczm.foodyou.shared.ui.utility.formatCompact
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun AddToStashDialog(
    food: FoodSnapshot,
    servingQuantity: AbsoluteQuantity?,
    packageQuantity: AbsoluteQuantity?,
    types: List<QuantityType>,
    suggestions: List<Quantity>,
    initialQuantity: Quantity,
    onDismissRequest: () -> Unit,
    onAdded: () -> Unit,
) {
    val viewModel: AddToStashViewModel = koinViewModel()
    LaunchedCollectWithLifecycle(viewModel.addedUiEvent) { onAdded() }

    val stashes = viewModel.stashes.collectAsStateWithLifecycle().value ?: return

    var chosenStashId by rememberSaveable { mutableStateOf<String?>(null) }
    val stashId =
        (stashes.find { it.id.value.toString() == chosenStashId } ?: stashes.firstOrNull())?.id

    var type by rememberSaveable { mutableStateOf(initialQuantity.type) }
    val formField =
        rememberQuantityFormField(
            defaultValue = rememberSaveable { initialQuantity.amount.formatCompact() }
        )
    val snapshot =
        formField.textFieldState.text
            .toString()
            .toDoubleOrNull()
            ?.takeIf { it > 0 }
            ?.let { amount ->
                MeasuredFoodSnapshot(
                    snapshot = food,
                    quantity =
                        FoodSnapshotQuantityUpdateService.map(
                            quantity = type.toQuantity(amount),
                            servingQuantity = servingQuantity,
                            packageQuantity = packageQuantity,
                        ),
                )
            }
            // A remote product can have a package or serving size of zero.
            ?.takeIf { it.quantity.absoluteQuantity.forceWeight() > 0.grams }

    var isSaving by remember { mutableStateOf(false) }
    val onSave = {
        if (snapshot != null && !isSaving) {
            isSaving = true
            viewModel.add(snapshot, stashId)
        }
    }

    // Dismissing while saving would leave the added event waiting for the next dialog.
    val onDismiss = { if (!isSaving) onDismissRequest() }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            FilledTonalButton(
                onClick = onSave,
                shapes = ButtonDefaults.shapes(),
                enabled = snapshot != null && !isSaving,
            ) {
                Text(stringResource(Res.string.action_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
        title = { Text(stringResource(Res.string.action_add_to_stash)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuantitySuggestions(
                    suggestions = suggestions,
                    selectedType = type,
                    formField = formField,
                    packageQuantity = packageQuantity,
                    servingQuantity = servingQuantity,
                    onSelectQuantity = {
                        type = it.type
                        formField.textFieldState.setTextAndPlaceCursorAtEnd(
                            it.amount.formatCompact()
                        )
                    },
                    contentPadding = PaddingValues(),
                )
                QuantityInput(
                    selectedType = type,
                    types = types,
                    formField = formField,
                    onSelectType = { type = it },
                    onKeyboardAction = onSave,
                )
                if (stashes.isEmpty()) Text(stringResource(Res.string.description_first_stash))
                else
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        stashes.forEach { stash ->
                            FilterChip(
                                selected = stash.id == stashId,
                                onClick = { chosenStashId = stash.id.value.toString() },
                                label = { Text(stash.name) },
                            )
                        }
                    }
            }
        },
    )
}
