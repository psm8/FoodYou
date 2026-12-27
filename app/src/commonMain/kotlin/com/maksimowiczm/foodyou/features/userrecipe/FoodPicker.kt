package com.maksimowiczm.foodyou.features.userrecipe

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.SearchViewModel
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Searches every food and recipe, and gives the one tapped to [onPick]. */
@Composable
fun FoodPicker(
    textFieldState: TextFieldState,
    onPick: (FoodSnapshotId.Tracked) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    searchViewModel: SearchViewModel = koinViewModel { parametersOf(null) },
    onBarcodeScan: (String) -> Unit = {},
) {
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
        searchViewModel = searchViewModel,
        onBarcodeScan = onBarcodeScan,
        modifier = modifier,
    )
}
