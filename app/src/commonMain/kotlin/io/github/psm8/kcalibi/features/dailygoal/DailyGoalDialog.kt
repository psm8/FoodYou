package io.github.psm8.kcalibi.features.dailygoal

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
import com.maksimowiczm.foodyou.common.domain.Energy
import com.maksimowiczm.foodyou.common.getOrNull
import com.maksimowiczm.foodyou.shared.ui.utility.EnergyFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.LocalEnergyUnit
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.dailygoal.DailyGoalError
import io.github.psm8.kcalibi.dailygoal.maxDailyGoal
import io.github.psm8.kcalibi.dailygoal.parseDailyGoal
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** Asks for the goal from today on. [goal] is the current one, null when there is none. */
@Composable
internal fun DailyGoalDialog(
    goal: Energy?,
    onDismissRequest: () -> Unit,
    onSet: (Energy) -> Unit,
    onRemove: () -> Unit,
) {
    val unit = LocalEnergyUnit.current
    val text = rememberTextFieldState(goal?.toDouble(unit)?.roundToInt()?.toString().orEmpty())
    val typed = parseDailyGoal(text.text.toString(), unit)
    val error = (typed as? Result.Error)?.error?.takeIf { text.text.isNotEmpty() }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            FilledTonalButton(
                onClick = { typed.getOrNull()?.let(onSet) },
                shapes = ButtonDefaults.shapes(),
                enabled = typed is Result.Success,
            ) {
                Text(stringResource(Res.string.action_save))
            }
        },
        dismissButton = {
            if (goal != null)
                TextButton(onClick = onRemove, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(Res.string.action_remove_daily_goal))
                }
            TextButton(onClick = onDismissRequest, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
        title = { Text(stringResource(Res.string.headline_daily_goal)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(Res.string.description_daily_goal))
                OutlinedTextField(
                    state = text,
                    label = { Text(stringResource(Res.string.headline_daily_goal)) },
                    suffix = { Text(unit.stringResource()) },
                    supportingText = error?.let { { Text(it.message()) } },
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
            }
        },
    )
}

@Composable
private fun DailyGoalError.message(): String =
    when (this) {
        DailyGoalError.NotANumber -> stringResource(Res.string.error_invalid_number)
        DailyGoalError.NotPositive -> stringResource(Res.string.error_value_must_be_positive)
        DailyGoalError.TooLarge ->
            stringResource(
                Res.string.error_value_at_most,
                maxDailyGoal.inUnit(LocalEnergyUnit.current).stringResource(),
            )
    }
