package com.maksimowiczm.foodyou.features.stash

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maksimowiczm.foodyou.features.diary.rememberIsTracked
import com.maksimowiczm.foodyou.shared.ui.component.ArrowBackIconButton
import com.maksimowiczm.foodyou.shared.ui.component.LoadingScreen
import com.maksimowiczm.foodyou.shared.ui.extension.add
import com.maksimowiczm.foodyou.shared.ui.utility.LocalDateFormatter
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.QuantityFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import foodyou.app.generated.resources.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun StashListScreen(onBack: () -> Unit, onAddFood: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel: StashListViewModel = koinViewModel()
    val stashes = viewModel.stashes.collectAsStateWithLifecycle().value
    val batchDialogViewModel: BatchDialogViewModel = koinViewModel()
    val openBatch = batchDialogViewModel.uiState.collectAsStateWithLifecycle().value
    // The choice made on the form of a new diary entry.
    val isTracked by rememberIsTracked()

    when (val mode = openBatch?.mode) {
        null -> Unit
        BatchDialogMode.Eating ->
            EatDialog(
                state = openBatch,
                onDismissRequest = batchDialogViewModel::close,
                onSelectMeal = batchDialogViewModel::selectMeal,
                onSelectDateTime = batchDialogViewModel::selectDateTime,
                onEat = { batchDialogViewModel.eat(it, isTracked) },
            )
        is BatchDialogMode.Correcting ->
            CorrectAmountDialog(
                state = openBatch,
                reason = mode.reason,
                onDismissRequest = batchDialogViewModel::close,
                onSelectReason = batchDialogViewModel::selectReason,
                onSelectMeal = batchDialogViewModel::selectMeal,
                onSelectDateTime = batchDialogViewModel::selectDateTime,
                onSave = { batchDialogViewModel.save(it, isTracked) },
            )
    }

    if (stashes == null) LoadingScreen(onBack, modifier)
    else
        StashListScreen(
            stashes = stashes,
            onBack = onBack,
            onAddFood = onAddFood,
            onCreate = viewModel::create,
            onEat = batchDialogViewModel::openToEat,
            onCorrectAmount = batchDialogViewModel::openToCorrect,
            modifier = modifier,
        )
}

@Composable
private fun StashListScreen(
    stashes: List<StashUiState>,
    onBack: () -> Unit,
    onAddFood: () -> Unit,
    onCreate: (String) -> Unit,
    onEat: (BatchId) -> Unit,
    onCorrectAmount: (BatchId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }

    if (showCreateDialog)
        CreateStashDialog(
            onDismissRequest = { showCreateDialog = false },
            onCreate = {
                showCreateDialog = false
                onCreate(it)
            },
        )

    Scaffold(
        modifier = modifier,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(Res.string.headline_stashes)) },
                navigationIcon = { ArrowBackIconButton(onBack) },
                actions = {
                    TextButton(
                        onClick = { showCreateDialog = true },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(Res.string.action_create_stash))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddFood,
                // The button hides its text from screen readers.
                icon = {
                    Icon(Icons.Outlined.Add, stringResource(Res.string.action_add_food))
                },
                text = { Text(stringResource(Res.string.action_add_food)) },
            )
        },
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = contentPadding.add(top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (stashes.isEmpty())
                item {
                    Text(
                        text = stringResource(Res.string.description_no_stashes),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            stashes.forEach { (stash, batches) ->
                item(key = stash.id.value.toString()) {
                    Text(
                        text = stash.name,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (batches.isEmpty())
                        Text(
                            text = stringResource(Res.string.neutral_stash_is_empty),
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                }
                items(items = batches, key = { it.id.value.toString() }) {
                    BatchListItem(
                        batch = it,
                        onEat = { onEat(it.id) },
                        onCorrectAmount = { onCorrectAmount(it.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchListItem(
    batch: Batch,
    onEat: () -> Unit,
    onCorrectAmount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val addedOn =
        remember(batch.addedAt) {
            batch.addedAt.toLocalDateTime(TimeZone.currentSystemDefault()).date
        }

    ListItem(
        headlineContent = { Text(batch.snapshot.snapshot.headline(LocalFoodNameSelector.current)) },
        modifier =
            modifier.clickable(
                onClickLabel = stringResource(Res.string.action_eat),
                onClick = onEat,
            ),
        supportingContent = {
            Text(
                stringResource(
                    Res.string.neutral_added_on,
                    LocalDateFormatter.current.formatDateShort(addedOn),
                )
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(batch.amountLeft.stringResource())
                IconButton(onClick = onCorrectAmount, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        Icons.Outlined.Edit,
                        stringResource(Res.string.headline_how_much_is_left),
                    )
                }
            }
        },
    )
}

@Composable
private fun CreateStashDialog(onDismissRequest: () -> Unit, onCreate: (String) -> Unit) {
    val name = rememberTextFieldState()

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            FilledTonalButton(
                onClick = { onCreate(name.text.toString().trim()) },
                shapes = ButtonDefaults.shapes(),
                enabled = name.text.isNotBlank(),
            ) {
                Text(stringResource(Res.string.action_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
        title = { Text(stringResource(Res.string.action_create_stash)) },
        text = {
            OutlinedTextField(
                state = name,
                label = { Text(stringResource(Res.string.product_name)) },
                lineLimits = TextFieldLineLimits.SingleLine,
            )
        },
    )
}
