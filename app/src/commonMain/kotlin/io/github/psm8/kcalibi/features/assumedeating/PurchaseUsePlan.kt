package io.github.psm8.kcalibi.features.assumedeating

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.shared.ui.saveable.jsonSaver
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.assumedeating.EatingHabits
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.assumedeating.UseChoice
import io.github.psm8.kcalibi.assumedeating.defaultUsePeriod
import io.github.psm8.kcalibi.assumedeating.needsUsePeriod
import kotlin.time.Clock
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * The use plan in a dialog that adds food. [last] is used where the user changes nothing. For a
 * dish it also asks about the [ingredients], unless they are null.
 */
@Stable
internal class PurchaseUsePlan(
    private val last: UseChoice,
    private val state: UsePlanUiState,
    form: MutableState<UsePlanForm>,
    private val ingredients: DishIngredients?,
) {
    private var form by form

    // An open period stays open in the last choice, so that the question still comes later.
    fun purchase(food: MeasuredFoodSnapshot) =
        Purchase(food, form.choice, lastChoice = last, ingredients?.answerFor(food))

    fun isCompleteFor(food: MeasuredFoodSnapshot): Boolean =
        form.isComplete(mustChoosePeriod = food.mustChoosePeriod())

    // Reads the clock each time, because food is added on the day the user confirms.
    private fun MeasuredFoodSnapshot.mustChoosePeriod(): Boolean =
        needsUsePeriod(last, state.dailyGoals.goalAt(Clock.System.now()))

    /** One line that opens on a tap, or the whole question when [food] needs an answer. */
    @Composable
    fun Input(food: MeasuredFoodSnapshot?) {
        var isOpen by rememberSaveable { mutableStateOf(false) }
        val mustChoose = food?.mustChoosePeriod() == true
        val period = last.period ?: defaultUsePeriod
        val suitedMeals = last.suitedMeals.orEmpty()

        if (food != null) ingredients?.Input(food)
        if (isOpen || mustChoose) {
            // Stays open when a smaller amount makes the question unnecessary.
            LaunchedEffect(Unit) { isOpen = true }
            UsePlanInput(
                lastPeriod = period.takeUnless { mustChoose },
                lastSuitedMeals = suitedMeals,
                state = state,
                form = form,
                onChange = { form = it },
            )
        } else
            TextButton(onClick = { isOpen = true }, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Outlined.Schedule, contentDescription = null)
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Column {
                    Text(stringResource(Res.string.neutral_use_period, period.label()))
                    Text(
                        stringResource(
                            Res.string.neutral_suited_meals,
                            state.mealNames(suitedMeals),
                        )
                    )
                }
            }
    }
}

/**
 * Null until everything it needs is loaded.
 *
 * @param offersIngredients whether a dish can take its ingredients out of the stashes.
 * @param cookedBefore the dishes saved together with this food that take theirs first.
 * @param tookIngredients what was answered before for the same dish, null when nothing was.
 */
@Composable
internal fun rememberPurchaseUsePlan(
    offersIngredients: Boolean = true,
    cookedBefore: List<MeasuredFoodSnapshot> = emptyList(),
    tookIngredients: Boolean? = null,
    lastChoice: (EatingHabits) -> UseChoice,
): PurchaseUsePlan? {
    val viewModel: UsePlanViewModel = koinViewModel()
    val stashes = koinViewModel<DishIngredientsViewModel>().stashes.collectAsStateWithLifecycle()
    val isAccepted = rememberSaveable { mutableStateOf(tookIngredients ?: true) }
    val form =
        rememberSaveable(stateSaver = jsonSaver<UsePlanForm>()) { mutableStateOf(UsePlanForm()) }
    val state = viewModel.uiState.collectAsStateWithLifecycle().value ?: return null
    val ingredients = DishIngredients(stashes.value ?: return null, cookedBefore, isAccepted)
    return PurchaseUsePlan(
        lastChoice(state.habits),
        state,
        form,
        ingredients.takeIf { offersIngredients },
    )
}
