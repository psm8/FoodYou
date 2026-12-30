package io.github.psm8.kcalibi.features.assumedeating

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.features.home.ui.HomeFoodState
import com.maksimowiczm.foodyou.features.home.ui.HomeMealState
import com.maksimowiczm.foodyou.features.home.ui.MealCard
import com.valentinilk.shimmer.Shimmer
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.assumedeating.AssumedPortion
import org.jetbrains.compose.resources.stringResource

/**
 * The current meal as it looks among the meals of the day. It has no buttons to add food, because
 * those add it to the selected day and this is always today.
 */
@Composable
internal fun CurrentMealCard(
    state: HomeMealState.Linked,
    shimmer: Shimmer,
    contentPadding: PaddingValues,
    onEntry: (HomeFoodState.Id) -> Unit,
    onDeleteFood: (HomeFoodState.Id) -> Unit,
    onSkip: (List<AssumedPortion>) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(Res.string.headline_current_meal),
            modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        // Without the key a collapsed lunch would leave dinner collapsed.
        key(state.id) {
            MealCard(
                state = state,
                shimmer = shimmer,
                onEntry = onEntry,
                onDeleteFood = onDeleteFood,
                onSkip = onSkip,
            )
        }
    }
}
