package com.maksimowiczm.foodyou.features.stash

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.SearchViewModel
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.capabilities.foodtoadd.takingIngredients
import com.maksimowiczm.foodyou.capabilities.foodtoadd.toPurchase
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.features.userrecipe.FoodPicker
import com.maksimowiczm.foodyou.shared.ui.component.DiscardChangesDialog
import com.maksimowiczm.foodyou.shared.ui.extension.LaunchedCollectWithLifecycle
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.QuantityFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.assumedeating.ChosenPlan
import io.github.psm8.kcalibi.assumedeating.EatingHabits
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.features.assumedeating.UsedIngredients
import io.github.psm8.kcalibi.features.assumedeating.rememberPurchaseUsePlan
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Adds several foods to one stash: the foods found are collected and saved all at once.
 *
 * @param createdProductId a product made with [onCreateProduct], opened as if it had been found.
 */
@Composable
fun AddFoodsScreen(
    onBack: () -> Unit,
    onCreateProduct: () -> Unit,
    createdProductId: UserProductId?,
    onCreatedProductOpened: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: AddFoodsViewModel = koinViewModel()
    val foods by viewModel.foods.collectAsStateWithLifecycle()
    val stashes by viewModel.stashes.collectAsStateWithLifecycle()
    val openFood by viewModel.openFood.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()

    val searchViewModel: SearchViewModel = koinViewModel { parametersOf(null) }
    val searchText = rememberTextFieldState()

    LaunchedEffect(createdProductId) {
        if (createdProductId != null) {
            viewModel.open(FoodSnapshotId.UserProduct(createdProductId.value))
            onCreatedProductOpened()
        }
    }

    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val unavailableMessage = stringResource(Res.string.error_food_not_loaded)
    LaunchedCollectWithLifecycle(viewModel.uiEvents) { event ->
        when (event) {
            AddFoodsUiEvent.Saved -> onBack()
            AddFoodsUiEvent.Unavailable -> {
                // Launched, because showing it suspends and would hold back the next event.
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val _ = snackbarHostState.showSnackbar(unavailableMessage)
                }
            }
        }
    }

    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
    if (showDiscardDialog)
        DiscardChangesDialog(onDismissRequest = { showDiscardDialog = false }, onDiscard = onBack) {
            Text(stringResource(Res.string.question_discard_foods))
        }
    val isBackBlocked = isSaving || foods.isNotEmpty()
    val onBlockedBack = { if (!isSaving) showDiscardDialog = true }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = isBackBlocked,
        onBackCompleted = onBlockedBack,
    )

    var showFoods by rememberSaveable { mutableStateOf(false) }
    if (showFoods)
        FoodsToAddSheet(
            foods = foods,
            onDismissRequest = { showFoods = false },
            onClick = viewModel::openAdded,
            onRemove = {
                if (foods.size == 1) showFoods = false
                viewModel.remove(it)
            },
        )

    // After the sheet, so that the dialog opens on top of it.
    openFood?.let { open ->
        key(open) {
            OpenFoodDialog(
                open = open,
                lastChoice = { viewModel.lastChoice(open, it) },
                cookedBefore = viewModel.cookedBefore(open),
                onDismissRequest = viewModel::close,
                onConfirm = {
                    viewModel.confirm(it)
                    if (open.index == null) {
                        searchText.clearText()
                        searchViewModel.search(null)
                    }
                },
            )
        }
    }

    Scaffold(
        modifier = modifier,
        bottomBar = {
            AddFoodsBar(
                foodCount = foods.size,
                stashes = stashes,
                isSaving = isSaving,
                onShowFoods = { showFoods = true },
                onCreateProduct = {
                    // A food still loading would open in place of the created product.
                    viewModel.close()
                    onCreateProduct()
                },
                onSave = viewModel::save,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // The search has its own top bar, and the bottom bar keeps clear of the system itself.
        contentWindowInsets = WindowInsets(),
    ) { contentPadding ->
        FoodPicker(
            textFieldState = searchText,
            onPick = viewModel::open,
            onBack = { if (isBackBlocked) onBlockedBack() else onBack() },
            searchViewModel = searchViewModel,
            onBarcodeScan = viewModel::openScanned,
            modifier = Modifier.padding(contentPadding).consumeWindowInsets(contentPadding),
        )
    }
}

@Composable
private fun OpenFoodDialog(
    open: OpenFood,
    lastChoice: (EatingHabits) -> ChosenPlan,
    cookedBefore: List<MeasuredFoodSnapshot>,
    onDismissRequest: () -> Unit,
    onConfirm: (Purchase) -> Unit,
) {
    val (snapshot, isLiquid) = open.food
    val usePlan =
        rememberPurchaseUsePlan(
            cookedBefore = cookedBefore,
            tookIngredients = open.food.takesIngredients,
            lastChoice = lastChoice,
        ) ?: return

    FoodAmountDialog(
        title = snapshot.snapshot.headline(LocalFoodNameSelector.current),
        confirmLabel =
            stringResource(
                if (open.index == null) Res.string.action_add else Res.string.action_save
            ),
        food = snapshot,
        isLiquid = isLiquid,
        onDismissRequest = onDismissRequest,
        onConfirm = { onConfirm(usePlan.purchase(it)) },
        canConfirm = usePlan::isCompleteFor,
        moreInput = { usePlan.Input(it) },
    )
}

@Composable
private fun AddFoodsBar(
    foodCount: Int,
    stashes: List<Stash>?,
    isSaving: Boolean,
    onShowFoods: () -> Unit,
    onCreateProduct: () -> Unit,
    onSave: (StashId?) -> Unit,
) {
    var chosenStashId by rememberSaveable { mutableStateOf<String?>(null) }

    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .union(WindowInsets.ime)
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                )
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            // Until the stashes are loaded it is unknown where the foods would go.
            if (foodCount > 0 && stashes != null) {
                val stashId = stashes.selectedOrFirst(chosenStashId)

                StashPicker(
                    stashes = stashes,
                    selectedId = stashId,
                    onSelect = { chosenStashId = it.value.toString() },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onShowFoods, shapes = ButtonDefaults.shapes()) {
                        Text(
                            pluralStringResource(
                                Res.plurals.neutral_foods_to_add,
                                foodCount,
                                foodCount,
                            )
                        )
                        Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = null)
                    }
                    Button(
                        onClick = { onSave(stashId) },
                        shapes = ButtonDefaults.shapes(),
                        enabled = !isSaving,
                    ) {
                        Text(stringResource(Res.string.action_save))
                    }
                }
            }
            TextButton(onClick = onCreateProduct, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.headline_create_product))
            }
        }
    }
}

@Composable
private fun FoodsToAddSheet(
    foods: List<FoodToAdd>,
    onDismissRequest: () -> Unit,
    onClick: (Int) -> Unit,
    onRemove: (Int) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismissRequest) {
        LazyColumn {
            itemsIndexed(foods) { index, food ->
                val snapshot = food.snapshot
                ListItem(
                    headlineContent = {
                        Text(snapshot.snapshot.headline(LocalFoodNameSelector.current))
                    },
                    modifier = Modifier.clickable { onClick(index) },
                    supportingContent = {
                        Column {
                            Text(snapshot.quantity.stringResource())
                            if (food.toPurchase().takesIngredients)
                                UsedIngredients(
                                    dish = snapshot,
                                    cookedBefore = foods.take(index).takingIngredients(),
                                )
                        }
                    },
                    trailingContent = {
                        IconButton(
                            onClick = { onRemove(index) },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                Icons.Outlined.Delete,
                                stringResource(Res.string.action_delete),
                            )
                        }
                    },
                )
            }
        }
    }
}
