package com.maksimowiczm.foodyou.features.stash

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.Quantity
import com.maksimowiczm.foodyou.common.domain.food.QuantityType
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/** Opens a dialog that adds [food] to a stash. */
@Composable
fun AddToStashIconButton(
    food: FoodSnapshot,
    servingQuantity: AbsoluteQuantity?,
    packageQuantity: AbsoluteQuantity?,
    types: List<QuantityType>,
    suggestions: List<Quantity>,
    initialQuantity: Quantity,
    onAdded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDialog by rememberSaveable { mutableStateOf(false) }

    IconButton(
        onClick = { showDialog = true },
        shapes = IconButtonDefaults.shapes(),
        modifier = modifier,
    ) {
        Icon(
            imageVector = Icons.Outlined.Kitchen,
            contentDescription = stringResource(Res.string.action_add_to_stash),
        )
    }

    if (showDialog)
        AddToStashDialog(
            food = food,
            servingQuantity = servingQuantity,
            packageQuantity = packageQuantity,
            types = types,
            suggestions = suggestions,
            initialQuantity = initialQuantity,
            onDismissRequest = { showDialog = false },
            onAdded = {
                showDialog = false
                onAdded()
            },
        )
}
