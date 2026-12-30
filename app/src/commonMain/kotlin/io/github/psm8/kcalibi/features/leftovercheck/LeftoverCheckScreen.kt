package io.github.psm8.kcalibi.features.leftovercheck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.maksimowiczm.foodyou.capabilities.foodtoadd.toPurchase
import com.maksimowiczm.foodyou.features.diary.rememberIsTracked
import com.maksimowiczm.foodyou.features.stash.StashPicker
import com.maksimowiczm.foodyou.shared.ui.component.ArrowBackIconButton
import com.maksimowiczm.foodyou.shared.ui.component.DiscardChangesDialog
import com.maksimowiczm.foodyou.shared.ui.component.LoadingScreen
import com.maksimowiczm.foodyou.shared.ui.extension.LaunchedCollectWithLifecycle
import com.maksimowiczm.foodyou.shared.ui.extension.add
import com.maksimowiczm.foodyou.shared.ui.saveable.jsonSaver
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.QuantityFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.assumedeating.FoodLeft
import io.github.psm8.kcalibi.features.assumedeating.AssumedLabel
import io.github.psm8.kcalibi.features.assumedeating.Choice
import io.github.psm8.kcalibi.features.assumedeating.UsedIngredients
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Asks what is really left of the foods in a stash. They are saved together. */
@Composable
fun LeftoverCheckScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel: LeftoverCheckViewModel = koinViewModel()
    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    // The choice made on the form of a new diary entry.
    val isTracked by rememberIsTracked()
    LaunchedCollectWithLifecycle(viewModel.savedUiEvent) { onBack() }

    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
    if (showDiscardDialog)
        DiscardChangesDialog(onDismissRequest = { showDiscardDialog = false }, onDiscard = onBack) {
            Text(stringResource(Res.string.question_discard_check))
        }
    val isBackBlocked = isSaving || state != null && state.checkedCount > 0
    val onBlockedBack = { if (!isSaving) showDiscardDialog = true }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = isBackBlocked,
        onBackCompleted = onBlockedBack,
    )
    val onBackClick = { if (isBackBlocked) onBlockedBack() else onBack() }

    if (state == null) {
        LoadingScreen(onBackClick, modifier)
        return
    }

    var openFoodId by
        rememberSaveable(stateSaver = jsonSaver()) { mutableStateOf<StashFoodId?>(null) }
    val openFood = state.foods.find { it.id == openFoodId }
    if (openFood != null)
        CheckFoodDialog(
            food = openFood,
            lastChoice = { viewModel.lastChoice(openFood, it) },
            onDismissRequest = { openFoodId = null },
            onLeft = { left, isThrownAway ->
                openFoodId = null
                viewModel.answerAmount(openFood, left, isThrownAway)
            },
            onNew = {
                openFoodId = null
                viewModel.answerNew(openFood, it)
            },
        )

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(Res.string.headline_leftover_check)) },
                navigationIcon = { ArrowBackIconButton(onBackClick) },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            if (state.checkedCount > 0)
                SaveBar(state.checkedCount, isSaving, onSave = { viewModel.save(isTracked) })
        },
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = contentPadding.add(top = 8.dp, bottom = 8.dp),
        ) {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(Res.string.description_leftover_check))
                    if (state.stashes.size > 1)
                        StashPicker(
                            stashes = state.stashes,
                            selectedId = state.stashId,
                            onSelect = viewModel::selectStash,
                        )
                    if (state.foods.isEmpty())
                        Text(stringResource(Res.string.neutral_no_food_to_check))
                }
            }
            items(state.foods) { food ->
                FoodToCheckListItem(
                    food = food,
                    onAnswer = { viewModel.answer(food.id, it) },
                    onEnterAmount = { openFoodId = food.id },
                    onClear = { viewModel.clearAnswer(food.id) },
                )
            }
        }
    }
}

@Composable
private fun SaveBar(checkedCount: Int, isSaving: Boolean, onSave: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                pluralStringResource(
                    Res.plurals.neutral_foods_checked,
                    checkedCount,
                    checkedCount,
                )
            )
            Button(onClick = onSave, shapes = ButtonDefaults.shapes(), enabled = !isSaving) {
                Text(stringResource(Res.string.action_save))
            }
        }
    }
}

private val nothingEaten = CheckAnswer.Left(FoodLeft.Everything, isThrownAway = false)
private val allGone = CheckAnswer.Left(FoodLeft.Nothing, isThrownAway = false)
private val allThrownAway = CheckAnswer.Left(FoodLeft.Nothing, isThrownAway = true)

@Composable
private fun FoodToCheckListItem(
    food: FoodToCheck,
    onAnswer: (CheckAnswer) -> Unit,
    onEnterAmount: () -> Unit,
    onClear: () -> Unit,
) {
    val typed = food.answer?.typedAmount()

    ListItem(
        headlineContent = {
            Text(food.expected.snapshot.headline(LocalFoodNameSelector.current))
        },
        supportingContent = {
            Column {
                Text(food.expected.quantity.stringResource())
                if (food.isAssumed) AssumedLabel()
                (food.answer as? CheckAnswer.New)
                    ?.food
                    ?.toPurchase()
                    ?.takeIf { it.takesIngredients }
                    ?.let { UsedIngredients(it.food, food.cookedBefore) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                            nothingEaten to Res.string.action_nothing_eaten,
                            allGone to Res.string.action_all_gone,
                            allThrownAway to Res.string.action_all_thrown_away,
                        )
                        .forEach { (answer, label) ->
                            Choice(
                                isSelected = food.answer == answer,
                                label = stringResource(label),
                                onClick = { onAnswer(answer) },
                            )
                        }
                    Choice(
                        isSelected = typed != null,
                        label = typed ?: stringResource(Res.string.action_enter_amount),
                        onClick = onEnterAmount,
                    )
                }
            }
        },
        trailingContent = {
            if (food.answer != null)
                IconButton(onClick = onClear, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Outlined.Close, stringResource(Res.string.action_clear))
                }
        },
    )
}

/** Null for an answer without a number. */
@Composable
private fun CheckAnswer.typedAmount(): String? =
    when (this) {
        is CheckAnswer.New ->
            stringResource(
                Res.string.neutral_new_amount,
                food.snapshot.quantity.stringResource(),
            )
        is CheckAnswer.Left ->
            (left as? FoodLeft.Amount)?.let {
                stringResource(
                    if (isThrownAway) Res.string.neutral_amount_left_rest_thrown_away
                    else Res.string.neutral_amount_left,
                    it.quantity.stringResource(),
                )
            }
    }
