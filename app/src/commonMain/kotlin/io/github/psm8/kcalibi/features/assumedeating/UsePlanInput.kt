package io.github.psm8.kcalibi.features.assumedeating

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val presetPeriods =
    listOf(
        UsePeriod.OneMeal,
        UsePeriod.Days(3),
        UsePeriod.Days(7),
        UsePeriod.Months(1),
        UsePeriod.Months(3),
    )

/** Asks how long food lasts and which meals it suits. */
@Composable
internal fun UsePlanInput(
    lastPeriod: UsePeriod?,
    lastSuitedMeals: Set<MealId>,
    state: UsePlanUiState,
    form: UsePlanForm,
    onChange: (UsePlanForm) -> Unit,
) {
    val isUntouched = form.period == null && form.customDays == null
    val period = if (isUntouched) lastPeriod else form.period
    val customDays =
        form.customDays
            ?: (period as? UsePeriod.Days)?.takeIf { it !in presetPeriods }?.count?.toString()
    val suitedMeals = form.suitedMeals ?: lastSuitedMeals

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(Res.string.headline_how_long_will_it_last),
            style = MaterialTheme.typography.titleSmall,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            presetPeriods.forEach {
                Choice(
                    label = it.label(),
                    isSelected = customDays == null && it == period,
                    onClick = { onChange(form.withPeriod(it)) },
                )
            }
            Choice(
                label = stringResource(Res.string.action_other_number_of_days),
                isSelected = customDays != null,
                onClick = { if (customDays == null) onChange(form.copy(customDays = "")) },
            )
        }
        if (customDays != null)
            OutlinedTextField(
                value = customDays,
                onValueChange = { onChange(form.copy(customDays = it)) },
                label = { Text(stringResource(Res.string.headline_number_of_days)) },
                isError = customDays.isNotEmpty() && period == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
            )
        Text(
            text = stringResource(Res.string.headline_suited_meals),
            style = MaterialTheme.typography.titleSmall,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.meals.forEach { meal ->
                val isSelected = meal.id in suitedMeals
                Choice(
                    label = meal.name,
                    isSelected = isSelected,
                    onClick = {
                        val changed =
                            if (isSelected) suitedMeals - meal.id else suitedMeals + meal.id
                        onChange(form.copy(suitedMeals = changed))
                    },
                )
            }
        }
        if (state.meals.none { it.id in suitedMeals })
            Text(
                text = stringResource(Res.string.neutral_suited_meals, state.mealNames(emptySet())),
                style = MaterialTheme.typography.bodySmall,
            )
    }
}

@Composable
internal fun Choice(label: String, isSelected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = isSelected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon =
            if (isSelected) {
                {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        Modifier.size(FilterChipDefaults.IconSize),
                    )
                }
            } else null,
    )
}

@Composable
internal fun UsePeriod.label(): String =
    when (this) {
        UsePeriod.OneMeal -> stringResource(Res.string.neutral_one_meal)
        UsePeriod.Days(7) -> stringResource(Res.string.neutral_a_week)
        is UsePeriod.Days -> pluralStringResource(Res.plurals.neutral_days, count, count)
        is UsePeriod.Months -> pluralStringResource(Res.plurals.neutral_months, count, count)
    }

@Composable
internal fun UsePlanUiState.mealNames(suitedMeals: Set<MealId>): String =
    meals
        .filter { it.id in suitedMeals }
        .ifEmpty { listOfNotNull(otherFoodMeal) }
        .joinToString { it.name }
        .ifEmpty { stringResource(Res.string.neutral_all_meals) }
