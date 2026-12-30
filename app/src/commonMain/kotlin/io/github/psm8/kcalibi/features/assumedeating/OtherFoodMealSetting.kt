package io.github.psm8.kcalibi.features.assumedeating

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fastfood
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Lets the user choose where food without suited meals goes. */
@Composable
fun OtherFoodMealSetting(colors: ListItemColors, modifier: Modifier = Modifier) {
    val viewModel: UsePlanViewModel = koinViewModel()
    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val byTimeOfDay = stringResource(Res.string.neutral_meals_by_time_of_day)

    SegmentedListItem(
        onClick = { isOpen = true },
        shapes = ListItemDefaults.shapes(),
        modifier = modifier,
        colors = colors,
        leadingContent = { Icon(Icons.Outlined.Fastfood, contentDescription = null) },
        supportingContent = {
            if (state != null) Text(state.otherFoodMeal?.name ?: byTimeOfDay)
        },
        content = { Text(stringResource(Res.string.headline_other_food_meal)) },
    )

    if (isOpen && state != null)
        AlertDialog(
            onDismissRequest = { isOpen = false },
            confirmButton = {
                TextButton(onClick = { isOpen = false }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
            title = { Text(stringResource(Res.string.headline_other_food_meal)) },
            text = {
                val choose = { id: MealId? ->
                    viewModel.chooseOtherFoodMeal(id)
                    isOpen = false
                }
                Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                    Text(stringResource(Res.string.description_other_food_meal))
                    MealOption(byTimeOfDay, state.otherFoodMeal == null) { choose(null) }
                    state.meals
                        .filter { it.timeWindow == Meal.TimeWindow.AllDay }
                        .forEach { meal ->
                            MealOption(meal.name, meal == state.otherFoodMeal) { choose(meal.id) }
                        }
                }
            },
        )
}

@Composable
private fun MealOption(label: String, isSelected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 48.dp)
                .selectable(selected = isSelected, role = Role.RadioButton, onClick = onSelect),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = isSelected, onClick = null)
        Text(label)
    }
}
