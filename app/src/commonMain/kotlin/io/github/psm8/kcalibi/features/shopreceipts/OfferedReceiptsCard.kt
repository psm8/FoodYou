package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Asks which receipts from before the shop was connected to add. */
@Composable
internal fun OfferedReceiptsCard(
    receipts: List<OfferedReceipt>,
    onTick: (ReceiptId, Boolean) -> Unit,
    onAddTicked: () -> Unit,
) {
    val ticked = receipts.count { it.isTicked }

    Card {
        Column {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(Res.string.question_add_bought_food),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    stringResource(
                        if (receipts.all { it.isCountedAsToday })
                            Res.string.description_add_latest_receipt
                        else Res.string.description_add_recent_receipts
                    )
                )
            }
            receipts.forEach { receipt ->
                HorizontalDivider()
                OfferedReceiptRow(receipt, onTick = { onTick(receipt.id, it) })
            }
            HorizontalDivider()
            Button(
                onClick = onAddTicked,
                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(
                    if (ticked == 0) stringResource(Res.string.action_add_no_receipts)
                    else pluralStringResource(Res.plurals.action_add_receipts, ticked, ticked)
                )
            }
        }
    }
}

@Composable
private fun OfferedReceiptRow(offered: OfferedReceipt, onTick: (Boolean) -> Unit) {
    val receipt = offered.receipt
    Row(
        modifier =
            Modifier.toggleable(
                    value = offered.isTicked,
                    role = Role.Checkbox,
                    onValueChange = onTick,
                )
                .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Checkbox(checked = offered.isTicked, onCheckedChange = null)
        Column(Modifier.weight(1f)) {
            ShopAndDate(offered.id.shop, receipt)
            if (offered.isCountedAsToday)
                Text(
                    text = stringResource(Res.string.neutral_counted_as_bought_today),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            Text(
                text = receipt.lines.joinToString { it.name },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(text = receipt.total.text(), style = MaterialTheme.typography.titleMedium)
    }
}
