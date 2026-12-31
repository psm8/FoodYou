package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.shared.ui.utility.EnergyFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.LocalEnergyUnit
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.QuantityFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import io.github.psm8.kcalibi.shopreceipts.ProductMatch
import org.jetbrains.compose.resources.stringResource

/** Says which food was added, or why none was. */
@Composable
internal fun LineOutcomeText(outcome: LineOutcome) {
    Text(
        text = outcome.text(),
        color =
            if (outcome is LineOutcome.Added) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** Says that the user chose something else for later receipts, which this line does not show. */
@Composable
internal fun LaterMatchText(match: ProductMatch) {
    val text =
        when (match) {
            ProductMatch.NotFood -> stringResource(Res.string.neutral_later_not_food)
            is ProductMatch.Food -> {
                val size = match.pieceQuantity ?: match.packageQuantity
                val food = listOfNotNull(match.food.name(), size?.stringResource()).joinToString()
                stringResource(Res.string.neutral_later_food, food)
            }
        }
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun LineOutcome.text(): String =
    when (this) {
        is LineOutcome.Added -> stringResource(Res.string.neutral_line_added, food.text())
        is LineOutcome.NotMine -> stringResource(Res.string.neutral_line_not_mine, food.text())
        is LineOutcome.NothingLeft ->
            stringResource(Res.string.neutral_line_nothing_left, food.snapshot.name())
        is LineOutcome.NoCalories ->
            stringResource(Res.string.neutral_line_no_calories, found.food.name())
        is LineOutcome.NoPackSize ->
            stringResource(Res.string.neutral_line_no_pack_size, found.food.name())
        LineOutcome.NoFood -> stringResource(Res.string.neutral_line_no_food)
        LineOutcome.NoPublicBarcode -> stringResource(Res.string.neutral_line_no_barcode)
        LineOutcome.NotFood -> stringResource(Res.string.neutral_line_not_food)
        LineOutcome.Bag -> stringResource(Res.string.neutral_line_bag)
        LineOutcome.Returned -> stringResource(Res.string.neutral_line_returned)
        LineOutcome.BoughtBeforeConnecting ->
            stringResource(Res.string.neutral_line_before_connecting)
        LineOutcome.NotLookedUp.BeingLookedUp ->
            stringResource(Res.string.neutral_line_being_looked_up)
        LineOutcome.NotLookedUp.OpenFoodFactsOff ->
            stringResource(Res.string.neutral_line_open_food_facts_off)
        LineOutcome.NotLookedUp.TriedAgainLater ->
            stringResource(Res.string.neutral_line_tried_again_later)
    }

/** Such as "Skyr (Piatnica), 2 x package (800 g), 520 kcal". */
@Composable
private fun MeasuredFoodSnapshot.text(): String {
    val name = snapshot.name()
    val amount = quantity.stringResource()
    val energy =
        measuredNutritionFacts.energy.value?.inUnit(LocalEnergyUnit.current)?.stringResource()
    return listOfNotNull(name, amount, energy).joinToString()
}

@Composable private fun FoodSnapshot.name(): String = headline(LocalFoodNameSelector.current)
