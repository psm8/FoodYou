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
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.SearchViewModel
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.openfoodfacts.OpenFoodFactsSearchExtension
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.UserFoodSearchExtension
import com.maksimowiczm.foodyou.common.domain.food.AvailableQuantityTypesService
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.QuantitySuggestionsCalculator
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.search.SearchQuery
import com.maksimowiczm.foodyou.features.userrecipe.IngredientSearchScreen
import com.maksimowiczm.foodyou.shared.ui.component.DiscardChangesDialog
import com.maksimowiczm.foodyou.shared.ui.extension.LaunchedCollectWithLifecycle
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.QuantityFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import foodyou.app.generated.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Adds several foods to one stash: each food found is put on a list, which is saved all at once.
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

    // The instance that IngredientSearchScreen uses, since both belong to this screen.
    val searchViewModel: SearchViewModel = koinViewModel { parametersOf(null) }
    val searchText = rememberTextFieldState()

    LaunchedEffect(createdProductId) {
        if (createdProductId != null) {
            viewModel.open(FoodSnapshotId.UserProduct(createdProductId.value))
            onCreatedProductOpened()
        }
    }
    OpenFoodWithSearchedBarcode(searchViewModel, viewModel::open)

    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val recipeMessage = stringResource(Res.string.neutral_recipes_not_in_stash)
    val unavailableMessage = stringResource(Res.string.error_food_not_loaded)
    LaunchedCollectWithLifecycle(viewModel.uiEvents) { event ->
        when (event) {
            AddFoodsUiEvent.Saved -> onBack()
            is AddFoodsUiEvent.Unavailable -> {
                val message =
                    if (event.id is FoodSnapshotId.UserRecipe) recipeMessage else unavailableMessage
                // Launched, because showing it suspends and would hold back the next event.
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val _ = snackbarHostState.showSnackbar(message)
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

    var showList by rememberSaveable { mutableStateOf(false) }
    if (showList)
        FoodsToAddSheet(
            foods = foods,
            onDismissRequest = { showList = false },
            onClick = viewModel::openListed,
            onRemove = {
                if (foods.size == 1) showList = false
                viewModel.remove(it)
            },
        )

    // After the sheet, so that the dialog opens on top of it.
    openFood?.let { open ->
        OpenFoodDialog(
            open = open,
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

    Scaffold(
        modifier = modifier,
        bottomBar = {
            AddFoodsBar(
                foodCount = foods.size,
                stashes = stashes,
                isSaving = isSaving,
                onShowList = { showList = true },
                onCreateProduct = onCreateProduct,
                onSave = viewModel::save,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // The search has its own top bar, and the bottom bar keeps clear of the system itself.
        contentWindowInsets = WindowInsets(),
    ) { contentPadding ->
        IngredientSearchScreen(
            recipeId = null,
            onBack = { if (isBackBlocked) onBlockedBack() else onBack() },
            onFoodDataCentralProduct = { id, _ ->
                viewModel.open(FoodSnapshotId.FoodDataCentral(id.fdcId))
            },
            onOpenFoodFactsProduct = { id, _ ->
                viewModel.open(FoodSnapshotId.OpenFoodFacts(id.barcode))
            },
            onUserProduct = { id, _ -> viewModel.open(FoodSnapshotId.UserProduct(id.value)) },
            onUserRecipe = { id, _ -> viewModel.open(FoodSnapshotId.UserRecipe(id.value)) },
            onSwissFoodCompositionProduct = { id, _ ->
                viewModel.open(FoodSnapshotId.SwissFoodComposition(id.value))
            },
            placeholder = stringResource(Res.string.action_search_foods),
            textFieldState = searchText,
            modifier = Modifier.padding(contentPadding).consumeWindowInsets(contentPadding),
        )
    }
}

/** Saves a tap after a scan: opens the food with exactly the barcode searched for. */
@Composable
private fun OpenFoodWithSearchedBarcode(
    searchViewModel: SearchViewModel,
    onOpen: (FoodSnapshotId.Tracked) -> Unit,
) {
    val query by searchViewModel.searchQuery.collectAsStateWithLifecycle()
    val barcode = (query as? SearchQuery.Barcode)?.barcode
    val userFood =
        searchViewModel.extension<UserFoodSearchExtension>().pages.collectAsLazyPagingItems()
    val openFoodFacts =
        searchViewModel.extension<OpenFoodFactsSearchExtension>().pages.collectAsLazyPagingItems()

    val found =
        if (barcode == null || userFood.loadState.refresh is LoadState.Loading) null
        else
            findByBarcode(
                barcode = barcode,
                userFood = userFood.itemSnapshotList.items,
                openFoodFacts = openFoodFacts.itemSnapshotList.items,
            )

    // Remembered, so that a cancelled food does not open again after a rotation.
    var openedBarcode by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(barcode, found) {
        if (barcode == null) openedBarcode = null
        else if (found != null && openedBarcode != barcode) {
            openedBarcode = barcode
            onOpen(found)
        }
    }
}

@Composable
private fun OpenFoodDialog(
    open: OpenFood,
    onDismissRequest: () -> Unit,
    onConfirm: (MeasuredFoodSnapshot) -> Unit,
) {
    val (snapshot, isLiquid) = open.food
    val servingQuantity = snapshot.quantity.servingQuantity
    val packageQuantity = snapshot.quantity.packageQuantity

    FoodAmountDialog(
        title = snapshot.snapshot.headline(LocalFoodNameSelector.current),
        confirmLabel =
            stringResource(
                if (open.index == null) Res.string.action_add else Res.string.action_save
            ),
        food = snapshot.snapshot,
        servingQuantity = servingQuantity,
        packageQuantity = packageQuantity,
        types =
            AvailableQuantityTypesService.getAvailableTypes(
                isLiquid = isLiquid,
                servingQuantity = servingQuantity,
                packageQuantity = packageQuantity,
            ),
        suggestions =
            QuantitySuggestionsCalculator.getSuggestions(
                isLiquid = isLiquid,
                servingQuantity = servingQuantity,
                packageQuantity = packageQuantity,
            ),
        initialQuantity = snapshot.quantity.toQuantity(),
        onDismissRequest = onDismissRequest,
        onConfirm = onConfirm,
    )
}

@Composable
private fun AddFoodsBar(
    foodCount: Int,
    stashes: List<Stash>?,
    isSaving: Boolean,
    onShowList: () -> Unit,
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
                    TextButton(onClick = onShowList, shapes = ButtonDefaults.shapes()) {
                        Text(
                            pluralStringResource(
                                Res.plurals.neutral_foods_on_list,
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
            itemsIndexed(foods) { index, (snapshot) ->
                ListItem(
                    headlineContent = {
                        Text(snapshot.snapshot.headline(LocalFoodNameSelector.current))
                    },
                    modifier = Modifier.clickable { onClick(index) },
                    supportingContent = { Text(snapshot.quantity.stringResource()) },
                    trailingContent = {
                        IconButton(
                            onClick = { onRemove(index) },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                Icons.Outlined.Delete,
                                stringResource(Res.string.action_remove_from_list),
                            )
                        }
                    },
                )
            }
        }
    }
}
