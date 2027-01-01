package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Scale
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.capabilities.foodtoadd.FoodToAdd
import io.github.psm8.kcalibi.photologging.domain.NameSuggestion
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import org.jetbrains.compose.resources.stringResource

/** Lets the user say what the product of a line is, or change what they or its barcode said. */
@Composable
internal fun MatchLineSheet(
    state: LineUiState,
    suggestedFood: SuggestedFood?,
    onDismissRequest: () -> Unit,
    onConfirmSuggestedFood: (FoodToAdd) -> Unit,
    onEnterPackSize: () -> Unit,
    onChooseFood: () -> Unit,
    onOwnProduct: () -> Unit,
    onNotFood: () -> Unit,
) {
    val found = state.found
    val foodName = found?.food?.headline(LocalFoodNameSelector.current)
    val isUnmatched = state.outcome is LineOutcome.Unmatched

    ModalBottomSheet(onDismissRequest = onDismissRequest) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text(
                text = stringResource(Res.string.question_what_is_product, state.line.name),
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text =
                    stringResource(
                        if (isUnmatched) Res.string.description_match_line
                        else Res.string.description_change_match
                    ),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (state.suggestion != null)
                SuggestionCard(
                    line = state.line,
                    suggestion = state.suggestion,
                    suggested = suggestedFood,
                    onConfirmFood = onConfirmSuggestedFood,
                    onSearch = onChooseFood,
                    onNotFood = onNotFood,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            if (state.outcome is LineOutcome.NoPackSize)
                Option(
                    icon = Icons.Outlined.Scale,
                    title = stringResource(Res.string.action_enter_pack_size),
                    description = foodName.orEmpty(),
                    onClick = onEnterPackSize,
                )
            Option(
                icon = Icons.Outlined.Search,
                title =
                    stringResource(
                        if (found == null) Res.string.action_choose_food
                        else Res.string.action_choose_another_food
                    ),
                description = stringResource(Res.string.description_choose_food_for_line),
                onClick = onChooseFood,
            )
            if (foodName == null && isUnmatched)
                Option(
                    icon = Icons.Outlined.Edit,
                    title = stringResource(Res.string.headline_create_product),
                    description = stringResource(Res.string.description_create_product_for_line),
                    onClick = onOwnProduct,
                )
            if (foodName != null && !found.isOwn)
                Option(
                    icon = Icons.Outlined.Edit,
                    title = stringResource(Res.string.action_correct_values),
                    description =
                        stringResource(
                            if (isUnmatched) Res.string.description_correct_values
                            else Res.string.description_correct_added_values,
                            foodName,
                        ),
                    onClick = onOwnProduct,
                )
            if (state.outcome != LineOutcome.NotFood && state.suggestion !is NameSuggestion.NotFood)
                Option(
                    icon = Icons.Outlined.Block,
                    title = stringResource(Res.string.action_not_food),
                    description = stringResource(Res.string.description_not_food),
                    onClick = onNotFood,
                )
        }
    }
}

@Composable
private fun Option(icon: ImageVector, title: String, description: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        modifier = Modifier.clickable(onClick = onClick),
        supportingContent = { Text(description) },
        leadingContent = { Icon(icon, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}
