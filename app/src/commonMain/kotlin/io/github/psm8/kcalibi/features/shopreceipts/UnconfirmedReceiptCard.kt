package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineId
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AskBeforeAddingCard(isOn: Boolean, onChange: (Boolean) -> Unit) {
    Card {
        Row(
            modifier =
                Modifier.toggleable(value = isOn, role = Role.Switch, onValueChange = onChange)
                    .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.headline_ask_before_adding),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(Res.string.description_ask_before_adding),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Switch(checked = isOn, onCheckedChange = null)
        }
    }
}

/** Asks which lines of a receipt to add. Those that cannot be added have no tick. */
@Composable
internal fun UnconfirmedReceiptCard(
    receipt: ReadableReceipt,
    onTick: (ReceiptLineId, Boolean) -> Unit,
    onConfirm: () -> Unit,
    onNotMine: (ReceiptLineId) -> Unit,
    onMine: (ReceiptLineId) -> Unit,
) {
    val ticked = receipt.ticks.count { it.value }

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(Res.string.question_add_food_from_receipt),
                style = MaterialTheme.typography.titleLarge,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    ShopAndDate(receipt.id.shop, receipt.receipt)
                    if (receipt.isCountedAsToday)
                        Text(
                            text = stringResource(Res.string.neutral_counted_as_bought_today),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                }
                Text(
                    text = receipt.receipt.total.text(),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Text(stringResource(Res.string.description_add_food_from_receipt))
            HorizontalDivider()
            receipt.lines.forEach { line ->
                if (line.isTicked == null) Line(line, onNotMine, onMine)
                else TickedLine(line, line.isTicked, onTick, onNotMine, onMine)
            }
            Button(
                onClick = onConfirm,
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(
                    if (ticked == 0) stringResource(Res.string.action_add_no_products)
                    else pluralStringResource(Res.plurals.action_add_products, ticked, ticked)
                )
            }
        }
    }
}

@Composable
private fun TickedLine(
    line: LineUiState,
    isTicked: Boolean,
    onTick: (ReceiptLineId, Boolean) -> Unit,
    onNotMine: (ReceiptLineId) -> Unit,
    onMine: (ReceiptLineId) -> Unit,
) {
    Row(
        modifier =
            Modifier.toggleable(
                value = isTicked,
                role = Role.Checkbox,
                onValueChange = { onTick(line.id, it) },
            ),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Checkbox(checked = isTicked, onCheckedChange = null)
        Box(Modifier.weight(1f)) { Line(line, onNotMine, onMine) }
    }
}
