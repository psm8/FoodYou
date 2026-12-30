package io.github.psm8.kcalibi.features.assumedeating

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotImage
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.shared.ui.component.FoodListItem
import com.maksimowiczm.foodyou.shared.ui.component.Image
import com.maksimowiczm.foodyou.shared.ui.utility.EnergyFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.LocalBlobResolver
import com.maksimowiczm.foodyou.shared.ui.utility.LocalEnergyUnit
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.QuantityFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.WeightFormatter.stringResource
import com.valentinilk.shimmer.Shimmer

/** An assumed portion among logged food: outlined instead of filled, and labelled. */
@Composable
fun AssumedFoodListItem(
    food: MeasuredFoodSnapshot,
    shimmer: Shimmer,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val nutrients = food.measuredNutritionFacts
    val shape = MaterialTheme.shapes.extraSmall

    Row(
        modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outline, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FoodListItem(
            headline = { Text(LocalFoodNameSelector.current.select(food.name)) },
            image =
                food.image?.let {
                    {
                        val size = Modifier.size(56.dp)
                        when (it) {
                            is FoodSnapshotImage.Blob ->
                                LocalBlobResolver.current.resolve(it.blob).Image(shimmer, size)
                            is FoodSnapshotImage.Uri -> it.uri.Image(shimmer, size)
                        }
                    }
                },
            proteins = { Text(nutrients.proteins.value?.stringResource() ?: "?") },
            carbohydrates = { Text(nutrients.carbohydrates.value?.stringResource() ?: "?") },
            fats = { Text(nutrients.fats.value?.stringResource() ?: "?") },
            energy = {
                Text(
                    nutrients.energy.value?.inUnit(LocalEnergyUnit.current)?.stringResource() ?: "?"
                )
            },
            quantity = { Text(food.quantity.stringResource()) },
            modifier = Modifier.weight(1f),
            overline = { AssumedLabel() },
        )
        SkipFoodButton(onSkip, Modifier.padding(end = 4.dp))
    }
}
