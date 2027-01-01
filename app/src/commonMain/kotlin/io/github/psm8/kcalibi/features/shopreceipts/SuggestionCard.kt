package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.capabilities.foodtoadd.FoodToAdd
import io.github.psm8.kcalibi.capabilities.foodtoadd.withQuantityOrNull
import io.github.psm8.kcalibi.photologging.domain.NameSuggestion
import io.github.psm8.kcalibi.shopreceipts.ReceiptLine
import org.jetbrains.compose.resources.stringResource

/**
 * Shows what the photo server suggests for a line, for the user to confirm with one tap.
 *
 * @param suggested null until the food of the [suggestion] begins to load.
 */
@Composable
internal fun SuggestionCard(
    line: ReceiptLine,
    suggestion: NameSuggestion,
    suggested: SuggestedFood?,
    onConfirmFood: (FoodToAdd) -> Unit,
    onSearch: () -> Unit,
    onNotFood: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isUnsure = suggestion.isUnsure
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color =
            if (isUnsure) MaterialTheme.colorScheme.surfaceContainerHighest
            else MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SuggestionLabel(isUnsure)
            when (suggestion) {
                is NameSuggestion.NameOnly ->
                    NameToSearch(
                        stringResource(Res.string.neutral_suggested_name),
                        suggestion.name,
                    ) {
                        onSearch()
                    }
                is NameSuggestion.NotFood -> {
                    SuggestedText(stringResource(Res.string.action_not_food))
                    ConfirmButton(isUnsure, onNotFood)
                }
                is NameSuggestion.Food ->
                    when {
                        suggested == null || suggested.isLoading -> {
                            SuggestedText(suggestion.name)
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                        suggested.food == null ->
                            NameToSearch(
                                stringResource(Res.string.error_suggestion_not_loaded),
                                suggestion.name,
                            ) {
                                onSearch()
                            }
                        else -> {
                            FoodOfLine(line, suggested.food)
                            ConfirmButton(isUnsure) { onConfirmFood(suggested.food) }
                        }
                    }
            }
        }
    }
}

@Composable
private fun SuggestionLabel(isUnsure: Boolean) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector =
                if (isUnsure) Icons.AutoMirrored.Outlined.HelpOutline
                else Icons.Outlined.AutoAwesome,
            contentDescription = null,
        )
        Text(
            text =
                stringResource(
                    if (isUnsure) Res.string.headline_unsure_suggestion
                    else Res.string.headline_suggestion
                ),
            style = MaterialTheme.typography.labelLarge,
        )
    }
    if (isUnsure)
        Text(
            text = stringResource(Res.string.warning_suggestion_unsure),
            style = MaterialTheme.typography.bodyMedium,
        )
}

/** With the calories of a pack or of the weight on the receipt, as far as the size is known. */
@Composable
private fun FoodOfLine(line: ReceiptLine, food: FoodToAdd) {
    val bought =
        if (line.isWeighed)
            food.snapshot.withQuantityOrNull((line.amount * 1000).grams.toAbsoluteQuantity())
        else food.snapshot.takeIf { food.isSizeKnownFor(line) }

    if (bought != null) return SuggestedText(bought.text())
    SuggestedText(food.snapshot.snapshot.name())
    if (!line.isWeighed)
        Text(
            text = stringResource(Res.string.neutral_suggestion_without_size),
            style = MaterialTheme.typography.bodyMedium,
        )
}

@Composable
private fun NameToSearch(explanation: String, name: String, onSearch: () -> Unit) {
    SuggestedText(name)
    Text(explanation, style = MaterialTheme.typography.bodyMedium)
    OutlinedButton(onClick = onSearch, shapes = ButtonDefaults.shapes()) {
        Text(stringResource(Res.string.action_search_suggested_name))
    }
}

@Composable
private fun SuggestedText(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun ConfirmButton(isUnsure: Boolean, onClick: () -> Unit) {
    val label = @Composable { Text(stringResource(Res.string.action_confirm_suggestion)) }
    if (isUnsure) OutlinedButton(onClick = onClick, shapes = ButtonDefaults.shapes()) { label() }
    else Button(onClick = onClick, shapes = ButtonDefaults.shapes()) { label() }
}
