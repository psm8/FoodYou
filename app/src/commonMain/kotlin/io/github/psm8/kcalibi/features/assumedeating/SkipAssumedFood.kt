package io.github.psm8.kcalibi.features.assumedeating

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NoMeals
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.maksimowiczm.foodyou.shared.ui.extension.LaunchedCollectWithLifecycle
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.assumedeating.AssumedPortion
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Returns what skips assumed portions and offers in a snackbar to undo it. */
@Composable
fun rememberSkipWithUndo(snackbarHostState: SnackbarHostState): (List<AssumedPortion>) -> Unit {
    val viewModel: SkipViewModel = koinViewModel()
    val scope = rememberCoroutineScope()
    val message = stringResource(Res.string.neutral_moved_to_later_meals)
    val undo = stringResource(Res.string.action_undo)

    LaunchedCollectWithLifecycle(viewModel.skippedUiEvent) { skipped ->
        // Launched, because showing it suspends and would hold back the next event.
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result =
                snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = undo,
                    // With an action it would stay until it is dismissed.
                    duration = SnackbarDuration.Long,
                )
            if (result == SnackbarResult.ActionPerformed) viewModel.undoSkip(skipped)
        }
    }

    return viewModel::skip
}

@Composable
internal fun SkipFoodButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(Res.string.action_mark_as_not_eaten)
    TooltipBox(
        positionProvider =
            TooltipDefaults.rememberTooltipPositionProvider(
                positioning = TooltipAnchorPosition.Above
            ),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Outlined.NoMeals, contentDescription = label)
        }
    }
}

@Composable
fun SkipMealButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(stringResource(Res.string.action_mark_all_assumed_as_not_eaten))
    }
}
