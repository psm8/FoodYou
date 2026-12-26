package com.maksimowiczm.foodyou.features.stash

import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/** Asks for the name of a new or an existing stash. */
@Composable
internal fun StashNameDialog(
    title: String,
    confirmLabel: String,
    onDismissRequest: () -> Unit,
    onConfirm: (String) -> Unit,
    initialName: String = "",
) {
    val name = rememberTextFieldState(initialName)

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            FilledTonalButton(
                onClick = { onConfirm(name.text.toString().trim()) },
                shapes = ButtonDefaults.shapes(),
                enabled = name.text.isNotBlank(),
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
            OutlinedTextField(
                state = name,
                label = { Text(stringResource(Res.string.product_name)) },
                lineLimits = TextFieldLineLimits.SingleLine,
            )
        },
    )
}
