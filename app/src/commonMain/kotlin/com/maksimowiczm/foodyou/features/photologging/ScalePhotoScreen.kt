package com.maksimowiczm.foodyou.features.photologging

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeGesturesPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import coil3.compose.AsyncImage
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.SearchViewModel
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.fooddatacentral.messageOrNull
import com.maksimowiczm.foodyou.capabilities.fooddetails.QuantityInput
import com.maksimowiczm.foodyou.capabilities.fooddetails.rememberQuantityFormField
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.ServingQuantity
import com.maksimowiczm.foodyou.features.diary.DiaryDateTimePicker
import com.maksimowiczm.foodyou.features.diary.rememberIsTracked
import com.maksimowiczm.foodyou.features.stash.FoodFromStash
import com.maksimowiczm.foodyou.features.stash.StashSourceInput
import com.maksimowiczm.foodyou.features.userrecipe.FoodPicker
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralApiError
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.photologging.domain.LooseFoodMatch
import com.maksimowiczm.foodyou.photologging.domain.RecognisedFood
import com.maksimowiczm.foodyou.shared.ui.barcodescanner.FullScreenCameraBarcodeScanner
import com.maksimowiczm.foodyou.shared.ui.component.ArrowBackIconButton
import com.maksimowiczm.foodyou.shared.ui.component.DiscardChangesDialog
import com.maksimowiczm.foodyou.shared.ui.extension.LaunchedCollectWithLifecycle
import com.maksimowiczm.foodyou.shared.ui.saveable.jsonSaver
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.QuantityFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.WeightFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.formatCompact
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.features.leftovercheck.PhotoPurposeInput
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Takes scale photos, and lists what was read from them to be checked and logged at once.
 *
 * @param isLeftoverCheck whether the photos show what is left unless the user says otherwise.
 * @param onCheckByHand leads from a leftover check to the one without photos.
 * @param createdRecipeId a recipe made with [onCreateRecipe], picked as if it had been found.
 */
@Composable
fun ScalePhotoScreen(
    isLeftoverCheck: Boolean,
    onBack: () -> Unit,
    onCheckByHand: () -> Unit,
    onCreateRecipe: () -> Unit,
    createdRecipeId: UserRecipeId?,
    onCreatedRecipePicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: ScalePhotoViewModel = koinViewModel { parametersOf(isLeftoverCheck) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isTracked by rememberIsTracked()

    // The photo a recipe is being created for.
    var recipePhotoId by
        rememberSaveable(stateSaver = jsonSaver()) { mutableStateOf<FoodDiaryEntryId?>(null) }
    LaunchedEffect(createdRecipeId) {
        if (createdRecipeId != null) {
            recipePhotoId?.let {
                viewModel.pickFood(it, FoodSnapshotId.UserRecipe(createdRecipeId.value))
            }
            onCreatedRecipePicked()
        }
    }

    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedCollectWithLifecycle(viewModel.uiEvents) { event ->
        val message =
            when (event) {
                ScalePhotoUiEvent.Saved -> return@LaunchedCollectWithLifecycle onBack()
                ScalePhotoUiEvent.FoodUnavailable -> Res.string.error_food_not_loaded
                ScalePhotoUiEvent.PhotoLost -> Res.string.error_photo_not_taken
                ScalePhotoUiEvent.FoodNotFound -> Res.string.neutral_no_food_found
                is ScalePhotoUiEvent.FoodSearchFailed ->
                    (event.error as? FoodDataCentralApiError)?.messageOrNull
                        ?: Res.string.error_food_search_failed
            }
        // Launched, because showing it suspends and would hold back the next event.
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val _ = snackbarHostState.showSnackbar(getString(message))
        }
    }

    var takesNextPhoto by rememberSaveable { mutableStateOf(false) }
    val state = uiState
    if (state == null || takesNextPhoto) {
        val hasPhotos = state != null
        val onCloseCamera = { if (hasPhotos) takesNextPhoto = false else onBack() }
        NavigationBackHandler(
            state = rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled = hasPhotos,
            onBackCompleted = onCloseCamera,
        )
        Box(modifier) {
            ScalePhotoCamera(
                onPhoto = {
                    takesNextPhoto = false
                    viewModel.addPhoto(it)
                },
                onClose = onCloseCamera,
            )
            // Also works without permission for the camera and without a connection.
            if (isLeftoverCheck && !hasPhotos)
                FilledTonalButton(
                    onClick = onCheckByHand,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.align(Alignment.TopStart).safeGesturesPadding(),
                ) {
                    Text(stringResource(Res.string.action_check_without_photo))
                }
            // Losing the only photo leads back here.
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
            )
        }
        return
    }

    val searchViewModel: SearchViewModel = koinViewModel { parametersOf(null) }
    val searchText = rememberTextFieldState()
    // The photo a food is being searched for.
    var searchPhotoId by
        rememberSaveable(stateSaver = jsonSaver()) { mutableStateOf<FoodDiaryEntryId?>(null) }
    searchPhotoId?.let { id ->
        NavigationBackHandler(
            state = rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled = true,
            onBackCompleted = { searchPhotoId = null },
        )
        FoodPicker(
            textFieldState = searchText,
            onPick = {
                searchPhotoId = null
                searchText.clearText()
                searchViewModel.search(null)
                viewModel.pickFood(id, it)
            },
            onBack = { searchPhotoId = null },
            searchViewModel = searchViewModel,
            modifier = modifier,
        )
        return
    }

    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
    if (showDiscardDialog)
        DiscardChangesDialog(
            onDismissRequest = { showDiscardDialog = false },
            onDiscard = {
                viewModel.leave()
                onBack()
            },
        ) {
            Text(stringResource(Res.string.question_discard_scale_photos))
        }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = true,
        onBackCompleted = { showDiscardDialog = true },
    )

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (isLeftoverCheck) Res.string.headline_leftover_check
                            else Res.string.headline_scale_photo
                        )
                    )
                },
                navigationIcon = { ArrowBackIconButton({ showDiscardDialog = true }) },
            )
        },
        bottomBar = {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { takesNextPhoto = true },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(Res.string.action_take_next_photo))
                }
                Button(
                    onClick = { viewModel.save(isTracked) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f),
                    enabled = state.canSave,
                ) {
                    Text(stringResource(Res.string.action_save))
                }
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Only eaten food is logged for a chosen meal and day.
            if (!isLeftoverCheck || state.photos.any { it.isEaten })
                DiaryDateTimePicker(
                    meals = state.meals,
                    selectedMeal = state.selectedMeal,
                    selectedDateTime = state.dateTime,
                    onMealChange = { viewModel.selectMeal(it.id) },
                    onDateChange = {
                        viewModel.selectDateTime(LocalDateTime(it, state.dateTime.time))
                    },
                    onTimeChange = {
                        viewModel.selectDateTime(LocalDateTime(state.dateTime.date, it))
                    },
                )
            state.photos.forEachIndexed { index, photo ->
                key(photo.id) {
                    PhotoRow(
                        photo = photo,
                        onRemove = { viewModel.removePhoto(photo.id) },
                    ) {
                        FoodForm(
                            state = photo,
                            onRetry = { viewModel.readPhoto(photo.id) },
                            onPickFood = { viewModel.pickFood(photo.id, it) },
                            onSearch = { searchPhotoId = photo.id },
                            onCreateRecipe = {
                                recipePhotoId = photo.id
                                onCreateRecipe()
                            },
                            onBarcodeScan = { viewModel.pickScanned(photo.id, it) },
                            onAmount = { viewModel.changeAmount(photo.id, it) },
                            onChooseServing = { viewModel.chooseServing(photo.id, it) },
                        )
                        PhotoPurposeInput(
                            photo = photo,
                            isMoreThanExpected = state.isMoreThanExpected(photo),
                            onChoosePurpose = { viewModel.choosePurpose(photo.id, it) },
                            onChooseStash = { viewModel.chooseStash(photo.id, it) },
                            onPurchase = { viewModel.setPurchase(photo.id, it) },
                        )
                        if (photo.isEaten)
                            StashSourceInput(
                                food = photo.measuredFood,
                                profileIds = listOf(state.profileId),
                                dateTime = state.dateTime,
                                savedEntry = null,
                                chosen = photo.chosenStashSource,
                                onChoose = { viewModel.chooseStashSource(photo.id, it) },
                                savedBefore =
                                    state.photos
                                        .take(index)
                                        .filter { it.isEaten }
                                        .mapNotNull { before ->
                                            before.measuredFood?.let {
                                                FoodFromStash(it, before.chosenStashSource)
                                            }
                                        },
                            )
                    }
                }
            }
        }
    }
}

/** The photo next to [form], which is shown once the photo is read. */
@Composable
private fun PhotoRow(
    photo: ScalePhotoUiState,
    onRemove: () -> Unit,
    form: @Composable ColumnScope.() -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(modifier = Modifier.weight(2f)) {
            AsyncImage(
                model = photo.photo?.value,
                contentDescription = null,
                modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large),
                contentScale = ContentScale.FillWidth,
            )
            IconButton(onClick = onRemove, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Outlined.Delete, stringResource(Res.string.action_remove_a_photo))
            }
        }
        Column(
            modifier = Modifier.weight(3f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (photo.reading == PhotoReading.InProgress) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(Res.string.neutral_reading_photo))
            } else form()
        }
    }
}

@Composable
private fun FoodForm(
    state: ScalePhotoUiState,
    onRetry: () -> Unit,
    onPickFood: (FoodSnapshotId.Tracked) -> Unit,
    onSearch: () -> Unit,
    onCreateRecipe: () -> Unit,
    onBarcodeScan: (String) -> Unit,
    onAmount: (String) -> Unit,
    onChooseServing: (Boolean) -> Unit,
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
    if (state.otherMatches.isNotEmpty()) OtherMatches(state.otherMatches, onPickFood)

    val formField =
        rememberQuantityFormField(defaultValue = remember { state.amount?.formatCompact() })
    LaunchedEffect(formField.textFieldState.text) {
        onAmount(formField.textFieldState.text.toString())
    }
    QuantityInput(
        selectedType = state.amountType,
        types = listOf(state.amountType),
        formField = formField,
        onSelectType = {},
        onKeyboardAction = {},
    )
    PortionChoice(state, onChooseServing)
    if (state.isWeightUnread)
        Text(
            text = stringResource(Res.string.error_weight_not_read),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
}

/** Whether an eaten recipe is logged as servings or by its weight. */
@Composable
private fun PortionChoice(state: ScalePhotoUiState, onChooseServing: (Boolean) -> Unit) {
    if (state.isServingWithoutScale)
        state.measuredFood?.let {
            Text(stringResource(Res.string.neutral_without_scale, it.quantity.stringResource()))
        }

    val portion = state.portion ?: return
    val servingQuantity = state.food?.snapshot?.quantity?.servingQuantity ?: return
    if (state.isEaten)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.isServingUsed,
                onClick = { onChooseServing(true) },
                label = {
                    Text(ServingQuantity(portion.servings).stringResource(servingQuantity))
                },
            )
            FilterChip(
                selected = !state.isServingUsed,
                onClick = { onChooseServing(false) },
                label = { Text(portion.weight.stringResource()) },
            )
        }
    if (state.food.readyWeight != null)
        Text(
            text =
                stringResource(
                    Res.string.neutral_ready_weight_converted,
                    portion.weight.stringResource(),
                ),
            style = MaterialTheme.typography.bodyMedium,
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
    if (state.isLoadingFood) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (state.food != null) {
        Text(
            text = state.food.snapshot.snapshot.headline(LocalFoodNameSelector.current),
            style = MaterialTheme.typography.titleLarge,
        )
        if (state.isFoodUnsure)
            Text(
                text = stringResource(Res.string.warning_food_unsure),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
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
private fun OtherMatches(matches: List<LooseFoodMatch>, onPick: (FoodSnapshotId.Tracked) -> Unit) {
    val nameSelector = LocalFoodNameSelector.current
    Text(
        text = stringResource(Res.string.headline_other_matches),
        style = MaterialTheme.typography.labelLarge,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        matches.forEach {
            SuggestionChip(
                onClick = { onPick(it.id) },
                label = { Text(nameSelector.select(it.name)) },
            )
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
