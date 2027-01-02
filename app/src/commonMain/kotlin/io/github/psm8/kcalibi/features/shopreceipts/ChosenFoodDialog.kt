package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.features.stash.FoodAmountDialog
import org.jetbrains.compose.resources.stringResource

/** Asks what one piece holds, or only to confirm the food when the receipt has the weight. */
@Composable
internal fun ChosenFoodDialog(
    chosen: ChosenFood,
    onDismissRequest: () -> Unit,
    onConfirm: (MeasuredFoodSnapshot) -> Unit,
) {
    val food = chosen.food.snapshot
    val line = chosen.line.line
    val name = food.snapshot.headline(LocalFoodNameSelector.current)

    if (line.isWeighed)
        AlertDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = {
                FilledTonalButton(
                    onClick = { onConfirm(food) },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(Res.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissRequest, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
            title = { Text(name) },
            text = { Text(stringResource(Res.string.description_match_weighed, line.name)) },
        )
    else
        FoodAmountDialog(
            title = stringResource(Res.string.question_how_much_in_one_piece),
            confirmLabel = stringResource(Res.string.action_save),
            food = food,
            isLiquid = chosen.food.isLiquid,
            onDismissRequest = onDismissRequest,
            onConfirm = onConfirm,
            startsEmpty = food.quantity.packageQuantity == null,
            moreInput = {
                Text(stringResource(Res.string.description_match_piece, line.name, name))
            },
        )
}
