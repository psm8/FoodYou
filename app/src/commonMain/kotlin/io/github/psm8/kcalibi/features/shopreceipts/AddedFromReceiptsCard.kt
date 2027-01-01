package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.pluralStringResource

/** Not one of the cards the user orders, because it is only there on days food was added. */
@Composable
fun AddedFromReceiptsCard(
    foods: List<MeasuredFoodSnapshot>,
    contentPadding: PaddingValues,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val nameSelector = LocalFoodNameSelector.current
    Surface(
        onClick = onOpen,
        modifier = modifier.padding(contentPadding).fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text =
                    pluralStringResource(
                        Res.plurals.neutral_added_from_receipts_today,
                        foods.size,
                        foods.size,
                    ),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = foods.joinToString { it.snapshot.headline(nameSelector) },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}
