package io.github.psm8.kcalibi.features.packaging

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
import com.maksimowiczm.foodyou.common.domain.food.toQuantityOrNull
import com.maksimowiczm.foodyou.shared.ui.utility.QuantityFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.WeightFormatter.stringResource
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.packaging.PackagingOnScale
import org.jetbrains.compose.resources.stringResource

/**
 * Says what the [packaging] takes off the weight on a photo, with a switch, or that the weight can
 * include it. Its weight can always be entered, because the photo server can miss it. The food is
 * shown in the [amountType] of the photo.
 */
@Composable
internal fun PackagingInput(
    packaging: PackagingOnScale,
    amountType: QuantityType,
    onChooseSubtraction: (Boolean) -> Unit,
    onEnterWeight: (Weight?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        val weight = packaging.weight
        if (weight != null)
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = packaging.isSubtracted,
                            role = Role.Switch,
                            onValueChange = onChooseSubtraction,
                        ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = packaging.label(weight, amountType),
                    modifier = Modifier.weight(1f),
                    color =
                        if (packaging.isTooHeavy) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Switch(checked = packaging.isSubtracted, onCheckedChange = null)
            }
        else if (packaging.isIncluded)
            Text(
                text = stringResource(Res.string.warning_packaging_included),
                style = MaterialTheme.typography.bodyMedium,
            )
        PackagingWeightButton(weight, onEnterWeight)
    }
}

@Composable
private fun PackagingOnScale.label(weight: Weight, amountType: QuantityType): String {
    if (isTooHeavy) return stringResource(Res.string.error_packaging_too_heavy)
    val food = amountType.toQuantityOrNull(foodWeight?.grams) as? AbsoluteQuantity
    return if (isSubtracted && food != null)
        stringResource(
            Res.string.neutral_packaging_subtracted,
            food.stringResource(),
            weight.stringResource(),
        )
    else stringResource(Res.string.action_subtract_packaging, weight.stringResource())
}
