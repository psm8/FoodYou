package com.maksimowiczm.foodyou.features.stash

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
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
import com.maksimowiczm.foodyou.shared.ui.saveable.jsonSaver
import com.maksimowiczm.foodyou.shared.ui.utility.LocalDateFormatter
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.QuantityFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashId
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.features.assumedeating.AssumedLabel
import io.github.psm8.kcalibi.features.assumedeating.ChangeUsePlanDialog
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun StashListScreen(
    onBack: () -> Unit,
    onAddFood: () -> Unit,
    onCheckLeftovers: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
            onCheckLeftovers = onCheckLeftovers,
            onCreate = viewModel::create,
            onRename = viewModel::rename,
            onChangePriority = viewModel::changePriority,
            onDelete = viewModel::delete,
            onMoveBatch = viewModel::moveBatch,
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
    onCheckLeftovers: () -> Unit,
    onCreate: (String) -> Unit,
    onRename: (StashId, String) -> Unit,
    onChangePriority: (StashId, Int) -> Unit,
    onDelete: (StashId) -> Unit,
    onMoveBatch: (BatchId, StashId) -> Unit,
    onEat: (BatchId) -> Unit,
    onCorrectAmount: (BatchId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }

    if (showCreateDialog)
        StashNameDialog(
            title = stringResource(Res.string.action_create_stash),
            confirmLabel = stringResource(Res.string.action_create),
            onDismissRequest = { showCreateDialog = false },
            onConfirm = {
                showCreateDialog = false
                onCreate(it)
            },
        )

    // Held here because a list item forgets its dialog when it scrolls out of view.
    var stashIdToRename by
        rememberSaveable(stateSaver = jsonSaver()) { mutableStateOf<StashId?>(null) }
    val stashToRename = stashes.map { it.stash }.find { it.id == stashIdToRename }
    if (stashToRename != null)
        StashNameDialog(
            title = stringResource(Res.string.action_rename_stash),
            confirmLabel = stringResource(Res.string.action_save),
            initialName = stashToRename.name,
            onDismissRequest = { stashIdToRename = null },
            onConfirm = {
                stashIdToRename = null
                onRename(stashToRename.id, it)
            },
        )

    var stashIdToDelete by
        rememberSaveable(stateSaver = jsonSaver()) { mutableStateOf<StashId?>(null) }
    val stashToDelete = stashes.map { it.stash }.find { it.id == stashIdToDelete }
    if (stashToDelete != null)
        DeleteStashDialog(
            stash = stashToDelete,
            onDismissRequest = { stashIdToDelete = null },
            onDelete = {
                stashIdToDelete = null
                onDelete(stashToDelete.id)
            },
        )

    var batchIdToMove by
        rememberSaveable(stateSaver = jsonSaver()) { mutableStateOf<BatchId?>(null) }
    val batchToMove = stashes.flatMap { it.batches }.find { it.id == batchIdToMove }
    if (batchToMove != null)
        MoveBatchDialog(
            batch = batchToMove,
            stashes = stashes.map { it.stash },
            onDismissRequest = { batchIdToMove = null },
            onMove = {
                batchIdToMove = null
                onMoveBatch(batchToMove.id, it)
            },
        )

    var batchIdToPlan by
        rememberSaveable(stateSaver = jsonSaver()) { mutableStateOf<BatchId?>(null) }
    val batchToPlan = stashes.flatMap { it.batches }.find { it.id == batchIdToPlan }
    if (batchToPlan != null)
        ChangeUsePlanDialog(
            batch = batchToPlan,
            usePlan = stashes.firstNotNullOfOrNull { it.usePlans[batchToPlan.id] },
            onDismissRequest = { batchIdToPlan = null },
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
            if (stashes.any { it.batches.isNotEmpty() })
                item {
                    FilledTonalButton(
                        onClick = onCheckLeftovers,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) {
                        Text(stringResource(Res.string.headline_leftover_check))
                    }
                }
            if (stashes.size > 1)
                item {
                    Text(
                        text = stringResource(Res.string.description_stash_priority),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            stashes.forEachIndexed { index, (stash, batches, usePlans) ->
                item(key = stash.id.value.toString()) {
                    StashHeader(
                        stash = stash,
                        isFirst = index == 0,
                        isLast = index == stashes.lastIndex,
                        onRename = { stashIdToRename = stash.id },
                        onChangePriority = { onChangePriority(stash.id, it) },
                        onDelete = {
                            if (batches.isEmpty()) onDelete(stash.id)
                            else stashIdToDelete = stash.id
                        },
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
                        isAssumed = it.id in usePlans,
                        onEat = { onEat(it.id) },
                        onCorrectAmount = { onCorrectAmount(it.id) },
                        onChangeUsePlan = { batchIdToPlan = it.id },
                        onMove = if (stashes.size > 1) ({ batchIdToMove = it.id }) else null,
                    )
                }
            }
        }
    }
}

/** [onMove] is null when there is no other stash. */
@Composable
private fun BatchListItem(
    batch: Batch,
    isAssumed: Boolean,
    onEat: () -> Unit,
    onCorrectAmount: () -> Unit,
    onChangeUsePlan: () -> Unit,
    onMove: (() -> Unit)?,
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
            Column {
                Text(
                    stringResource(
                        Res.string.neutral_added_on,
                        LocalDateFormatter.current.formatDateShort(addedOn),
                    )
                )
                if (isAssumed) AssumedLabel()
                TextButton(onClick = onChangeUsePlan, shapes = ButtonDefaults.shapes()) {
                    Text(
                        stringResource(
                            if (isAssumed) Res.string.action_change_use_plan
                            else Res.string.action_set_use_plan
                        )
                    )
                }
            }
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
                if (onMove != null)
                    IconButton(onClick = onMove, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            Icons.AutoMirrored.Outlined.DriveFileMove,
                            stringResource(Res.string.action_move_to_another_stash),
                        )
                    }
            }
        },
    )
}
