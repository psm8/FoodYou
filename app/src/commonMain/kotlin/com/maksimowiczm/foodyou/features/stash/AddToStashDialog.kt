package com.maksimowiczm.foodyou.features.stash

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.Quantity
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
import com.maksimowiczm.foodyou.shared.ui.extension.LaunchedCollectWithLifecycle
import com.maksimowiczm.foodyou.shared.ui.saveable.jsonSaver
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.assumedeating.needsUsePeriod
import io.github.psm8.kcalibi.features.assumedeating.PurchaseUsePlanInput
import io.github.psm8.kcalibi.features.assumedeating.UsePlanForm
import io.github.psm8.kcalibi.features.assumedeating.UsePlanViewModel
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun AddToStashDialog(
    food: FoodSnapshot,
    servingQuantity: AbsoluteQuantity?,
    packageQuantity: AbsoluteQuantity?,
    types: List<QuantityType>,
    suggestions: List<Quantity>,
    initialQuantity: Quantity,
    onDismissRequest: () -> Unit,
    onAdded: () -> Unit = onDismissRequest,
) {
    val viewModel: AddToStashViewModel = koinViewModel()
    LaunchedCollectWithLifecycle(viewModel.addedUiEvent) { onAdded() }

    val stashes = viewModel.stashes.collectAsStateWithLifecycle().value ?: return
    val usePlanViewModel: UsePlanViewModel = koinViewModel()
    val usePlanState = usePlanViewModel.uiState.collectAsStateWithLifecycle().value ?: return
    val lastChoice = usePlanState.habits.choiceFor(food.id)
    var usePlanForm by rememberSaveable(stateSaver = jsonSaver()) { mutableStateOf(UsePlanForm()) }

    var chosenStashId by rememberSaveable { mutableStateOf<String?>(null) }
    val stashId = stashes.selectedOrFirst(chosenStashId)
    var isSaving by remember { mutableStateOf(false) }

    FoodAmountDialog(
        title = stringResource(Res.string.action_add_to_stash),
        confirmLabel = stringResource(Res.string.action_add),
        food = food,
        servingQuantity = servingQuantity,
        packageQuantity = packageQuantity,
        types = types,
        suggestions = suggestions,
        initialQuantity = initialQuantity,
        // Dismissing while saving would leave the added event waiting for the next dialog.
        onDismissRequest = { if (!isSaving) onDismissRequest() },
        onConfirm = {
            if (!isSaving) {
                isSaving = true
                viewModel.add(Purchase(it, usePlanForm.choice(lastChoice)), stashId)
            }
        },
        canConfirm = {
            usePlanForm.isComplete(mustChoosePeriod = it.needsUsePeriod(lastChoice))
        },
        moreInput = { measured ->
            StashPicker(
                stashes = stashes,
                selectedId = stashId,
                onSelect = { chosenStashId = it.value.toString() },
            )
            PurchaseUsePlanInput(
                food = measured,
                last = lastChoice,
                state = usePlanState,
                form = usePlanForm,
                onChange = { usePlanForm = it },
            )
        },
    )
}
