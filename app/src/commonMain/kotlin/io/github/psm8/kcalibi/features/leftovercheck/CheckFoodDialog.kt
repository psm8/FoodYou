package io.github.psm8.kcalibi.features.leftovercheck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.features.stash.FoodAmountDialog
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.assumedeating.EatingHabits
import io.github.psm8.kcalibi.assumedeating.FoodLeft
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.assumedeating.UseChoice
import io.github.psm8.kcalibi.features.assumedeating.Choice
import io.github.psm8.kcalibi.features.assumedeating.rememberPurchaseUsePlan
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** What the typed amount says about the food. */
private enum class AmountMeaning(val label: StringResource) {
    RestEaten(Res.string.neutral_rest_was_eaten),
    RestThrownAway(Res.string.neutral_rest_was_thrown_away),
    New(Res.string.action_add_as_new),
}

/** Asks how much of a food is left, or how much of it was bought again. */
@Composable
internal fun CheckFoodDialog(
    food: FoodToCheck,
    lastChoice: (EatingHabits) -> UseChoice,
    cookedBefore: List<MeasuredFoodSnapshot>,
    onDismissRequest: () -> Unit,
    onLeft: (FoodSnapshotQuantity, isThrownAway: Boolean) -> Unit,
    onNew: (Purchase) -> Unit,
) {
    val usePlan =
        rememberPurchaseUsePlan(
            cookedBefore = cookedBefore,
            tookIngredients = (food.answer as? CheckAnswer.New)?.food?.takesIngredients,
            lastChoice = lastChoice,
        ) ?: return
    var meaning by rememberSaveable { mutableStateOf(food.answer.meaning) }

    FoodAmountDialog(
        title = food.expected.snapshot.headline(LocalFoodNameSelector.current),
        confirmLabel = stringResource(Res.string.action_confirm),
        food = food.expected,
        isLiquid = food.isLiquid,
        initialQuantity = (food.answer?.typedQuantity ?: food.expected.quantity).toQuantity(),
        onDismissRequest = onDismissRequest,
        onConfirm = {
            when (meaning) {
                AmountMeaning.RestEaten -> onLeft(it.quantity, false)
                AmountMeaning.RestThrownAway -> onLeft(it.quantity, true)
                AmountMeaning.New -> onNew(usePlan.purchase(it))
            }
        },
        canConfirm = { meaning != AmountMeaning.New || usePlan.isCompleteFor(it) },
        moreInput = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountMeaning.entries.forEach {
                    Choice(
                        isSelected = it == meaning,
                        label = stringResource(it.label),
                        onClick = { meaning = it },
                    )
                }
            }
            if (meaning == AmountMeaning.New) usePlan.Input(it)
        },
    )
}

private val CheckAnswer?.meaning: AmountMeaning
    get() =
        when (this) {
            is CheckAnswer.New -> AmountMeaning.New
            is CheckAnswer.Left ->
                if (isThrownAway) AmountMeaning.RestThrownAway else AmountMeaning.RestEaten
            null -> AmountMeaning.RestEaten
        }

private val CheckAnswer.typedQuantity: FoodSnapshotQuantity?
    get() =
        when (this) {
            is CheckAnswer.New -> food.snapshot.quantity
            is CheckAnswer.Left -> (left as? FoodLeft.Amount)?.quantity
        }
