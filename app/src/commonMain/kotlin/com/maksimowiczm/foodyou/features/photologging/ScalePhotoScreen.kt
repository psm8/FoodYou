package com.maksimowiczm.foodyou.features.photologging

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import coil3.compose.AsyncImage
import com.maksimowiczm.foodyou.capabilities.fooddetails.QuantityInput
import com.maksimowiczm.foodyou.capabilities.fooddetails.rememberQuantityFormField
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.features.diary.DiaryDateTimePicker
import com.maksimowiczm.foodyou.features.diary.rememberIsTracked
import com.maksimowiczm.foodyou.features.stash.StashSourceInput
import com.maksimowiczm.foodyou.features.userrecipe.IngredientSearchScreen
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.photologging.domain.RecognisedFood
import com.maksimowiczm.foodyou.shared.ui.barcodescanner.FullScreenCameraBarcodeScanner
import com.maksimowiczm.foodyou.shared.ui.component.ArrowBackIconButton
import com.maksimowiczm.foodyou.shared.ui.extension.LaunchedCollectWithLifecycle
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.formatCompact
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import com.maksimowiczm.foodyou.stash.domain.StashSource
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import foodyou.app.generated.resources.*
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Takes a scale photo, then shows what was read from it to be checked and logged.
 *
 * @param createdRecipeId a recipe made with [onCreateRecipe], picked as if it had been found.
 */
@Composable
fun ScalePhotoScreen(
    onBack: () -> Unit,
    onCreateRecipe: () -> Unit,
    createdRecipeId: UserRecipeId?,
    onCreatedRecipePicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: ScalePhotoViewModel = koinViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isTracked by rememberIsTracked()

    LaunchedEffect(createdRecipeId) {
        if (createdRecipeId != null) {
            viewModel.pickFood(FoodSnapshotId.UserRecipe(createdRecipeId.value))
            onCreatedRecipePicked()
        }
    }

    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val unavailableMessage = stringResource(Res.string.error_food_not_loaded)
    LaunchedCollectWithLifecycle(viewModel.uiEvents) { event ->
        when (event) {
            ScalePhotoUiEvent.Saved -> onBack()
            ScalePhotoUiEvent.FoodUnavailable -> {
                // Launched, because showing it suspends and would hold back the next event.
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val _ = snackbarHostState.showSnackbar(unavailableMessage)
                }
            }
        }
    }

    val state = uiState
    if (state == null) {
        ScalePhotoCamera(onPhoto = viewModel::openPhoto, onClose = onBack, modifier = modifier)
        return
    }

    // Kept with the query, which stays in the view model while the picker is closed.
    val searchText = rememberTextFieldState()
    var showSearch by rememberSaveable { mutableStateOf(false) }
    if (showSearch) {
        FoodPicker(
            textFieldState = searchText,
            onPick = {
                showSearch = false
                viewModel.pickFood(it)
            },
            onBack = { showSearch = false },
            modifier = modifier,
        )
        return
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.headline_scale_photo)) },
                navigationIcon = { ArrowBackIconButton(onBack) },
            )
        },
        bottomBar = {
            Button(
                onClick = { viewModel.save(isTracked) },
                shapes = ButtonDefaults.shapes(),
                modifier =
                    Modifier.fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                enabled = state.reading != PhotoReading.InProgress && state.measuredFood != null,
            ) {
                Text(stringResource(Res.string.action_save))
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { contentPadding ->
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(contentPadding)
                    .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AsyncImage(
                model = state.photo,
                contentDescription = null,
                modifier =
                    Modifier.fillMaxWidth().heightIn(max = 320.dp).clip(MaterialTheme.shapes.large),
                contentScale = ContentScale.Fit,
            )
            if (state.reading == PhotoReading.InProgress) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(Res.string.neutral_reading_photo))
            } else {
                EatenFoodForm(
                    state = state,
                    onRetry = viewModel::readPhoto,
                    onSearch = { showSearch = true },
                    onCreateRecipe = onCreateRecipe,
                    onBarcodeScan = viewModel::pickScanned,
                    onAmount = viewModel::changeAmount,
                    onSelectMeal = viewModel::selectMeal,
                    onSelectDateTime = viewModel::selectDateTime,
                    onChooseStashSource = viewModel::chooseStashSource,
                )
            }
        }
    }
}

@Composable
private fun FoodPicker(
    textFieldState: TextFieldState,
    onPick: (FoodSnapshotId.Tracked) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = true,
        onBackCompleted = onBack,
    )
    IngredientSearchScreen(
        recipeId = null,
        onBack = onBack,
        onFoodDataCentralProduct = { id, _ -> onPick(FoodSnapshotId.FoodDataCentral(id.fdcId)) },
        onOpenFoodFactsProduct = { id, _ -> onPick(FoodSnapshotId.OpenFoodFacts(id.barcode)) },
        onUserProduct = { id, _ -> onPick(FoodSnapshotId.UserProduct(id.value)) },
        onUserRecipe = { id, _ -> onPick(FoodSnapshotId.UserRecipe(id.value)) },
        onSwissFoodCompositionProduct = { id, _ ->
            onPick(FoodSnapshotId.SwissFoodComposition(id.value))
        },
        placeholder = stringResource(Res.string.action_search_foods),
        textFieldState = textFieldState,
        modifier = modifier,
    )
}

@Composable
private fun EatenFoodForm(
    state: ScalePhotoUiState,
    onRetry: () -> Unit,
    onSearch: () -> Unit,
    onCreateRecipe: () -> Unit,
    onBarcodeScan: (String) -> Unit,
    onAmount: (Double?) -> Unit,
    onSelectMeal: (MealId) -> Unit,
    onSelectDateTime: (LocalDateTime) -> Unit,
    onChooseStashSource: (StashSource?) -> Unit,
) {
    if (state.reading is PhotoReading.Failed) {
        Text(
            text = stringResource(state.reading.error.message),
            color = MaterialTheme.colorScheme.error,
        )
        FilledTonalButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) {
            Text(stringResource(Res.string.action_retry))
        }
    }

    FoodChoice(state, onSearch, onCreateRecipe, onBarcodeScan)

    val formField =
        rememberQuantityFormField(defaultValue = remember { state.amount?.formatCompact() })
    LaunchedEffect(formField.textFieldState.text) {
        onAmount(formField.textFieldState.text.toString().toDoubleOrNull())
    }
    QuantityInput(
        selectedType = state.amountType,
        types = listOf(state.amountType),
        formField = formField,
        onSelectType = {},
        onKeyboardAction = {},
    )
    if (state.isWeightUnread)
        Text(
            text = stringResource(Res.string.error_weight_not_read),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )

    DiaryDateTimePicker(
        meals = state.meals,
        selectedMeal = state.selectedMeal,
        selectedDateTime = state.dateTime,
        onMealChange = { onSelectMeal(it.id) },
        onDateChange = { onSelectDateTime(LocalDateTime(it, state.dateTime.time)) },
        onTimeChange = { onSelectDateTime(LocalDateTime(state.dateTime.date, it)) },
    )
    StashSourceInput(
        food = state.measuredFood,
        profileIds = listOf(state.profileId),
        dateTime = state.dateTime,
        savedEntry = null,
        chosen = state.chosenStashSource,
        onChoose = onChooseStashSource,
    )
}

/** The food, or what is known about it with the ways to find it. */
@Composable
private fun FoodChoice(
    state: ScalePhotoUiState,
    onSearch: () -> Unit,
    onCreateRecipe: () -> Unit,
    onBarcodeScan: (String) -> Unit,
) {
    if (state.food != null) {
        Text(
            text = state.food.snapshot.snapshot.headline(LocalFoodNameSelector.current),
            style = MaterialTheme.typography.titleLarge,
        )
        TextButton(onClick = onSearch, shapes = ButtonDefaults.shapes()) {
            Text(stringResource(Res.string.action_choose_another_food))
        }
        return
    }

    val recognised = (state.reading as? PhotoReading.Done)?.recognition?.food
    when (recognised) {
        is RecognisedFood.Loose ->
            Text(stringResource(Res.string.neutral_loose_food, recognised.name))
        RecognisedFood.UnknownPackage -> Text(stringResource(Res.string.neutral_unknown_package))
        RecognisedFood.UnknownMeal -> Text(stringResource(Res.string.neutral_unknown_meal))
        is RecognisedFood.Listed,
        null -> Unit
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (recognised == RecognisedFood.UnknownPackage) ScanBarcodeButton(onBarcodeScan)
        FilledTonalButton(onClick = onSearch, shapes = ButtonDefaults.shapes()) {
            Text(
                stringResource(
                    if (recognised == RecognisedFood.UnknownMeal) Res.string.action_choose_recipe
                    else Res.string.action_choose_food
                )
            )
        }
        if (recognised == RecognisedFood.UnknownMeal)
            FilledTonalButton(onClick = onCreateRecipe, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.headline_create_recipe))
            }
    }
}

@Composable
private fun ScanBarcodeButton(onBarcodeScan: (String) -> Unit) {
    var showScanner by rememberSaveable { mutableStateOf(false) }
    FullScreenCameraBarcodeScanner(
        visible = showScanner,
        onClose = { showScanner = false },
        onBarcodeScan = {
            showScanner = false
            onBarcodeScan(it)
        },
    )
    Button(onClick = { showScanner = true }, shapes = ButtonDefaults.shapes()) {
        Text(stringResource(Res.string.action_scan_barcode))
    }
}
