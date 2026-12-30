package io.github.psm8.kcalibi.features.packaging

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.shared.ui.utility.formatCompact
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.packaging.PackagingWeightError
import io.github.psm8.kcalibi.packaging.parsePackagingWeight
import org.jetbrains.compose.resources.stringResource

/** Asks what the empty pack weighs. [weight] is the known one. An empty field removes it. */
@Composable
internal fun PackagingWeightDialog(
    weight: Weight?,
    onDismissRequest: () -> Unit,
    onSave: (Weight?) -> Unit,
) {
    val text = rememberTextFieldState(weight?.grams?.formatCompact().orEmpty())
    val typed = parsePackagingWeight(text.text.toString())
    val error = (typed as? Result.Error)?.error

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            FilledTonalButton(
                onClick = {
                    if (typed is Result.Success) onSave(typed.data)
                    onDismissRequest()
                },
                shapes = ButtonDefaults.shapes(),
                enabled = error == null,
            ) {
                Text(stringResource(Res.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
        title = { Text(stringResource(Res.string.headline_packaging_weight)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(Res.string.description_packaging_weight))
                OutlinedTextField(
                    state = text,
                    label = { Text(stringResource(Res.string.headline_packaging_weight)) },
                    suffix = { Text(stringResource(Res.string.unit_gram_short)) },
                    supportingText = error?.let { { Text(it.message()) } },
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
            }
        },
    )
}

@Composable
private fun PackagingWeightError.message(): String =
    stringResource(
        when (this) {
            PackagingWeightError.NotANumber -> Res.string.error_invalid_number
            PackagingWeightError.Negative -> Res.string.error_value_must_be_positive
        }
    )
