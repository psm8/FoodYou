package io.github.psm8.kcalibi.features.assumedeating

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.QuantityFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.EntryStashes
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.assumedeating.IngredientOffer
import io.github.psm8.kcalibi.assumedeating.offerIngredients
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.jetbrains.compose.resources.stringResource

internal class DishIngredientsViewModel(stashService: StashService) : ViewModel() {
    /** Null until they are loaded. */
    val stashes =
        combine(stashService.observeStashes(), stashService.observeBatches()) { stashes, batches ->
                EntryStashes(stashes, batches, released = emptySet())
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue = null,
            )
}

/**
 * Asks whether a new dish takes its ingredients out of the [stashes], after the dishes in
 * [cookedBefore] took theirs. Asks nothing when there is nothing to take.
 */
@Stable
internal class DishIngredients(
    private val stashes: EntryStashes,
    private val cookedBefore: List<MeasuredFoodSnapshot>,
    isAccepted: MutableState<Boolean>,
) {
    private var isAccepted by isAccepted

    private fun offerFor(food: MeasuredFoodSnapshot): IngredientOffer? =
        stashes.offerIngredients(food, cookedBefore)

    /** Null when nothing was asked, so that nothing leaves a stash unseen. */
    fun answerFor(food: MeasuredFoodSnapshot): Boolean? = offerFor(food)?.let { isAccepted }

    @Composable
    fun Input(food: MeasuredFoodSnapshot) {
        val offer = offerFor(food) ?: return
        val nameSelector = LocalFoodNameSelector.current

        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .toggleable(
                        value = isAccepted,
                        role = Role.Checkbox,
                        onValueChange = { isAccepted = it },
                    )
                    .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(checked = isAccepted, onCheckedChange = null)
            Column {
                Text(
                    stringResource(
                        Res.string.action_take_ingredients_out,
                        offer.stashes.joinToString { it.name },
                    )
                )
                offer.ingredients.forEach {
                    Text(
                        text =
                            stringResource(
                                Res.string.neutral_food_and_amount,
                                it.snapshot.headline(nameSelector),
                                it.quantity.stringResource(),
                            ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (offer.isShort)
                    Text(
                        text = stringResource(Res.string.description_less_than_the_recipe_needs),
                        style = MaterialTheme.typography.bodySmall,
                    )
            }
        }
    }
}
