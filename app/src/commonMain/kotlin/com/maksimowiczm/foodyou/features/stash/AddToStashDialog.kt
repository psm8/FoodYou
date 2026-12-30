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
import com.maksimowiczm.foodyou.stash.domain.BatchId
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.features.assumedeating.rememberPurchaseUsePlan
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * @param offersIngredients whether a recipe can take its ingredients out of the stashes. Not for a
 *   dish that was in a stash before, because it is not cooked again.
 */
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
    offersIngredients: Boolean = true,
) {
    val viewModel: AddToStashViewModel = koinViewModel()
    LaunchedCollectWithLifecycle(viewModel.addedUiEvent) { onAdded() }

    val stashes = viewModel.stashes.collectAsStateWithLifecycle().value ?: return
    val usePlan = rememberPurchaseUsePlan(offersIngredients) { it.choiceFor(food.id) } ?: return
    // Kept when the system closes the app, so that confirming again adds nothing twice.
    val batchId = rememberSaveable(saver = jsonSaver()) { BatchId() }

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
                viewModel.add(usePlan.purchase(it), stashId, batchId)
            }
        },
        canConfirm = usePlan::isCompleteFor,
        moreInput = { measured ->
            StashPicker(
                stashes = stashes,
                selectedId = stashId,
                onSelect = { chosenStashId = it.value.toString() },
            )
            usePlan.Input(measured)
        },
    )
}
