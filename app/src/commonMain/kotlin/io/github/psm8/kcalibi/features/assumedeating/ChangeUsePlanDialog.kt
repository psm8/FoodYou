package io.github.psm8.kcalibi.features.assumedeating

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maksimowiczm.foodyou.shared.ui.utility.LocalDateFormatter
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import io.github.psm8.kcalibi.assumedeating.UsePlan
import io.github.psm8.kcalibi.assumedeating.needsUsePeriod
import io.github.psm8.kcalibi.stash.domain.Batch
import kotlin.time.Clock
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Changes the use plan of a batch. [usePlan] is null when it has none yet. */
@Composable
fun ChangeUsePlanDialog(batch: Batch, usePlan: UsePlan?, onDismissRequest: () -> Unit) {
    val viewModel: UsePlanViewModel = koinViewModel()
    val state = viewModel.uiState.collectAsStateWithLifecycle().value ?: return
    var form by rememberSaveable(stateSaver = usePlanFormSaver) { mutableStateOf(UsePlanForm()) }

    val last = state.habits.choiceFor(batch.snapshot.id)
    val lastDay = usePlan?.lastDay
    // A big purchase from a receipt has a use plan, whose period nobody chose.
    val needsUsePeriod =
        batch.needsUsePeriod(usePlan, last, state.dailyGoals.goalAt(Clock.System.now()))
    // A plan with a last day keeps it unless a new period is chosen, so none is preselected.
    val lastPeriod =
        when {
            needsUsePeriod -> null
            usePlan == null -> last.period
            lastDay == null -> UsePeriod.OneMeal
            else -> null
        }
    val lastSuitedMeals = (if (usePlan == null) last.suitedMeals else usePlan.suitedMeals).orEmpty()

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            FilledTonalButton(
                onClick = {
                    viewModel.changeUsePlan(batch.id, form.choice)
                    onDismissRequest()
                },
                shapes = ButtonDefaults.shapes(),
                enabled =
                    form.isComplete(
                        mustChoosePeriod = needsUsePeriod || usePlan == null && last.period == null
                    ),
            ) {
                Text(stringResource(Res.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
        title = { Text(batch.snapshot.snapshot.headline(LocalFoodNameSelector.current)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (usePlan != null) Text(stringResource(Res.string.description_change_use_plan))
                if (lastDay != null)
                    Text(
                        stringResource(
                            Res.string.neutral_lasts_until,
                            LocalDateFormatter.current.formatDateShort(lastDay),
                        )
                    )
                UsePlanInput(
                    lastPeriod = lastPeriod,
                    lastSuitedMeals = lastSuitedMeals,
                    state = state,
                    form = form,
                    onChange = { form = it },
                )
            }
        },
    )
}
