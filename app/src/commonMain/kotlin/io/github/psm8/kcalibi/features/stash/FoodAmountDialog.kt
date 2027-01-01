package io.github.psm8.kcalibi.features.stash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.capabilities.fooddetails.QuantityInput
import com.maksimowiczm.foodyou.capabilities.fooddetails.QuantitySuggestions
import com.maksimowiczm.foodyou.capabilities.fooddetails.rememberQuantityFormField
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.AvailableQuantityTypesService
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.Quantity
import com.maksimowiczm.foodyou.common.domain.food.QuantitySuggestionsCalculator
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
import com.maksimowiczm.foodyou.common.domain.food.amount
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.food.type
import com.maksimowiczm.foodyou.shared.ui.utility.formatCompact
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.capabilities.foodtoadd.measuredFoodOrNull
import org.jetbrains.compose.resources.stringResource

/** Works out the units and suggested amounts from the sizes of [food] and [isLiquid]. */
@Composable
internal fun FoodAmountDialog(
    title: String,
    confirmLabel: String,
    food: MeasuredFoodSnapshot,
    isLiquid: Boolean,
    onDismissRequest: () -> Unit,
    onConfirm: (MeasuredFoodSnapshot) -> Unit,
    initialQuantity: Quantity = food.quantity.toQuantity(),
    startsEmpty: Boolean = false,
    canConfirm: (MeasuredFoodSnapshot) -> Boolean = { true },
    moreInput: @Composable (MeasuredFoodSnapshot?) -> Unit = {},
) {
    val servingQuantity = food.quantity.servingQuantity
    val packageQuantity = food.quantity.packageQuantity

    FoodAmountDialog(
        title = title,
        confirmLabel = confirmLabel,
        food = food.snapshot,
        servingQuantity = servingQuantity,
        packageQuantity = packageQuantity,
        types =
            AvailableQuantityTypesService.getAvailableTypes(
                isLiquid = isLiquid,
                servingQuantity = servingQuantity,
                packageQuantity = packageQuantity,
            ),
        suggestions =
            QuantitySuggestionsCalculator.getSuggestions(
                isLiquid = isLiquid,
                servingQuantity = servingQuantity,
                packageQuantity = packageQuantity,
            ),
        initialQuantity = initialQuantity,
        onDismissRequest = onDismissRequest,
        onConfirm = onConfirm,
        startsEmpty = startsEmpty,
        canConfirm = canConfirm,
        moreInput = moreInput,
    )
}

/**
 * Asks for the amount of [food]. [onConfirm] gets the food only with an amount that can be used.
 *
 * @param startsEmpty whether only the unit of [initialQuantity] is used, because its amount would
 *   be a guess that is easily confirmed by mistake.
 * @param canConfirm whether [moreInput] is complete for the food with that amount.
 * @param moreInput shown below the amount. Gets the food as [onConfirm] would, or null.
 */
@Composable
internal fun FoodAmountDialog(
    title: String,
    confirmLabel: String,
    food: FoodSnapshot,
    servingQuantity: AbsoluteQuantity?,
    packageQuantity: AbsoluteQuantity?,
    types: List<QuantityType>,
    suggestions: List<Quantity>,
    initialQuantity: Quantity,
    onDismissRequest: () -> Unit,
    onConfirm: (MeasuredFoodSnapshot) -> Unit,
    startsEmpty: Boolean = false,
    canConfirm: (MeasuredFoodSnapshot) -> Boolean = { true },
    moreInput: @Composable (MeasuredFoodSnapshot?) -> Unit = {},
) {
    val startQuantity = remember {
        supportedQuantity(initialQuantity, types, servingQuantity, packageQuantity)
    }
    var type by rememberSaveable { mutableStateOf(startQuantity.type) }
    val formField =
        rememberQuantityFormField(
            defaultValue =
                rememberSaveable {
                    if (startsEmpty) "" else startQuantity.amount.formatCompact()
                }
        )
    val snapshot =
        measuredFoodOrNull(
            food = food,
            amount = formField.textFieldState.text.toString().toDoubleOrNull(),
            type = type,
            servingQuantity = servingQuantity,
            packageQuantity = packageQuantity,
        )
    val isComplete = snapshot != null && canConfirm(snapshot)
    val confirm = { if (snapshot != null && isComplete) onConfirm(snapshot) }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            FilledTonalButton(
                onClick = confirm,
                shapes = ButtonDefaults.shapes(),
                enabled = isComplete,
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
        title = { Text(title) },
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
                    onKeyboardAction = confirm,
                )
                moreInput(snapshot)
            }
        },
    )
}
