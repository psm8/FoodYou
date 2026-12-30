package io.github.psm8.kcalibi.features.packaging

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.shared.ui.utility.WeightFormatter.stringResource
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Shows on the details of a [food] what its empty pack weighs, and changes it on a tap. */
@Composable
fun PackagingWeightButton(food: FoodSnapshotId.Tracked, modifier: Modifier = Modifier) {
    val viewModel: PackagingWeightViewModel = koinViewModel()
    val weights = viewModel.packagingWeights.collectAsStateWithLifecycle().value ?: return
    PackagingWeightButton(weights.of(food), onChange = { viewModel.set(food, it) }, modifier)
}

/** [weight] is null when none is known. */
@Composable
internal fun PackagingWeightButton(
    weight: Weight?,
    onChange: (Weight?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    TextButton(
        onClick = { isOpen = true },
        shapes = ButtonDefaults.shapes(),
        modifier = modifier,
    ) {
        Text(
            if (weight == null) stringResource(Res.string.action_enter_packaging_weight)
            else stringResource(Res.string.neutral_packaging_weight, weight.stringResource())
        )
    }
    if (isOpen)
        PackagingWeightDialog(weight, onDismissRequest = { isOpen = false }, onSave = onChange)
}
