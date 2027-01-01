package io.github.psm8.kcalibi.features.photologging

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.features.privacy.PrivacyCard
import com.maksimowiczm.foodyou.features.privacy.PrivacyCardDefaults
import com.maksimowiczm.foodyou.features.privacy.PrivacyCardScope
import com.maksimowiczm.foodyou.features.privacy.ReceiptsDeletion
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/**
 * Says where scale photos and receipt lines go, sets up or removes the photo server and deletes
 * what it keeps.
 */
@Composable
fun PhotoServerPrivacyCard(
    isSetUp: Boolean,
    isDeletingPhotos: Boolean,
    onSetUp: () -> Unit,
    onRemove: () -> Unit,
    onDeletePhotos: () -> Unit,
    receiptsDeletion: ReceiptsDeletion?,
    onDeleteReceipts: () -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    if (showDeleteDialog)
        DeleteDialog(
            title = stringResource(Res.string.question_delete_all_photos),
            text = stringResource(Res.string.description_delete_all_photos),
            onDismissRequest = { showDeleteDialog = false },
            onDelete = {
                showDeleteDialog = false
                onDeletePhotos()
            },
        )
    var showDeleteReceiptsDialog by rememberSaveable { mutableStateOf(false) }
    if (showDeleteReceiptsDialog)
        DeleteDialog(
            title = stringResource(Res.string.question_delete_receipts),
            text = stringResource(Res.string.description_delete_receipts),
            onDismissRequest = { showDeleteReceiptsDialog = false },
            onDelete = {
                showDeleteReceiptsDialog = false
                onDeleteReceipts()
            },
        )

    PrivacyCard(
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.PhotoCamera,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Text(
                    text = stringResource(Res.string.headline_photo_server),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
            }
        },
        shape = shape,
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
        color = PrivacyCardDefaults.color(isSetUp),
        contentColor = PrivacyCardDefaults.contentColor(isSetUp),
        scope = remember(isSetUp) { PrivacyCardScope(isSetUp) },
    ) {
        Column {
            Text(stringResource(Res.string.description_photo_server))
            Spacer(Modifier.height(8.dp))
            Text(stringResource(Res.string.description_photo_server_receipts))
            if (isDeletingPhotos) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(Res.string.neutral_photos_not_deleted_yet))
            }
            if (isSetUp && receiptsDeletion != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(
                        when (receiptsDeletion) {
                            ReceiptsDeletion.Waiting -> Res.string.neutral_receipts_not_deleted_yet
                            ReceiptsDeletion.Done -> Res.string.neutral_receipts_deleted
                        }
                    )
                )
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(
                    onClick = if (isSetUp) onRemove else onSetUp,
                    label = {
                        Text(
                            stringResource(
                                if (isSetUp) Res.string.action_remove_photo_server
                                else Res.string.action_set_up_photo_server
                            )
                        )
                    },
                )
                if (isSetUp && !isDeletingPhotos)
                    Chip(
                        onClick = { showDeleteDialog = true },
                        label = { Text(stringResource(Res.string.action_delete_all_photos)) },
                    )
                if (isSetUp && receiptsDeletion != ReceiptsDeletion.Waiting)
                    Chip(
                        onClick = { showDeleteReceiptsDialog = true },
                        label = { Text(stringResource(Res.string.action_delete_receipts)) },
                    )
            }
        }
    }
}

@Composable
private fun DeleteDialog(
    title: String,
    text: String,
    onDismissRequest: () -> Unit,
    onDelete: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(onClick = onDelete, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
        title = { Text(title) },
        text = { Text(text) },
    )
}
