package io.github.psm8.kcalibi.features.dailygoal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.common.domain.EnergyUnit
import com.maksimowiczm.foodyou.features.home.ui.HomeUiState
import com.maksimowiczm.foodyou.shared.ui.utility.EnergyFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.LocalEnergyUnit
import foodyou.app.generated.resources.*
import kotlin.math.absoluteValue
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** The selected day against its goal. The goal can be changed only from today on. */
@Composable
fun GoalCard(home: HomeUiState, contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    val profileId = home.selectedProfileId ?: return
    val unit = LocalEnergyUnit.current
    var isDialogOpen by rememberSaveable { mutableStateOf(false) }

    GoalCard(
        state = remember(home, unit) { home.goalCard(unit) },
        unit = unit,
        onChangeGoal = { isDialogOpen = true },
        modifier = modifier.padding(contentPadding),
    )

    if (isDialogOpen) {
        val viewModel: DailyGoalViewModel = koinViewModel()
        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        DailyGoalDialog(
            goal = home.dailyGoals.goalOn(today),
            onDismissRequest = { isDialogOpen = false },
            onSet = {
                viewModel.setGoal(profileId, it)
                isDialogOpen = false
            },
            onRemove = {
                viewModel.removeGoal(profileId)
                isDialogOpen = false
            },
        )
    }
}

@Composable
private fun GoalCard(
    state: GoalCardUiState,
    unit: EnergyUnit,
    onChangeGoal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(Res.string.headline_daily_goal),
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (state.goal != null)
                    IconButton(onClick = onChangeGoal, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription =
                                stringResource(Res.string.action_change_daily_goal),
                        )
                    }
            }

            val total = state.total.orDash()
            Text(
                text =
                    if (state.goal == null) "$total ${unit.stringResource()}"
                    else
                        stringResource(
                            Res.string.neutral_calories_of_goal,
                            total,
                            "${state.goal} ${unit.stringResource()}",
                        ),
                style = MaterialTheme.typography.headlineMedium,
            )
            state.left?.let { CaloriesLeft(it, unit) }
            if (state.assumed != 0)
                LabelWithIcon(
                    icon = Icons.Outlined.HourglassEmpty,
                    text =
                        stringResource(
                            Res.string.neutral_including_assumed,
                            "${state.assumed.orDash()} ${unit.stringResource()}",
                        ),
                )
            if (state.goal == null)
                FilledTonalButton(onClick = onChangeGoal, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(Res.string.action_set_daily_goal))
                }
        }
    }
}

@Composable
private fun CaloriesLeft(left: Int, unit: EnergyUnit) {
    val amount = left.absoluteValue
    if (left < 0)
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.error) {
            LabelWithIcon(
                icon = Icons.Outlined.Warning,
                text =
                    pluralStringResource(
                        when (unit) {
                            EnergyUnit.Kilocalories -> Res.plurals.negative_exceeded_by_calories
                            EnergyUnit.Kilojoules -> Res.plurals.negative_exceeded_by_kilojoules
                        },
                        amount,
                        amount,
                    ),
            )
        }
    else
        Text(
            text =
                pluralStringResource(
                    when (unit) {
                        EnergyUnit.Kilocalories -> Res.plurals.neutral_remaining_calories
                        EnergyUnit.Kilojoules -> Res.plurals.neutral_remaining_kilojoules
                    },
                    amount,
                    amount,
                ),
            style = MaterialTheme.typography.bodyMedium,
        )
}

@Composable
private fun LabelWithIcon(icon: ImageVector, text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Int?.orDash(): String = this?.toString() ?: stringResource(Res.string.em_dash)
