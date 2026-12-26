package com.maksimowiczm.foodyou.features.stash

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.stash.domain.Stash
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/** The name of a stash and what can be done with it. Deleting asks first when it [hasFood]. */
@Composable
internal fun StashHeader(
    stash: Stash,
    hasFood: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onRename: (String) -> Unit,
    onChangePriority: (Int) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showRenameDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }

    if (showRenameDialog)
        StashNameDialog(
            title = stringResource(Res.string.action_rename_stash),
            confirmLabel = stringResource(Res.string.action_save),
            initialName = stash.name,
            onDismissRequest = { showRenameDialog = false },
            onConfirm = {
                showRenameDialog = false
                onRename(it)
            },
        )
    if (showDeleteDialog)
        DeleteStashDialog(
            stash = stash,
            onDismissRequest = { showDeleteDialog = false },
            onDelete = {
                showDeleteDialog = false
                onDelete()
            },
        )

    Row(
        modifier = modifier.padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stash.name,
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleMedium,
        )
        StashMenu(
            stash = stash,
            isFirst = isFirst,
            isLast = isLast,
            onRename = { showRenameDialog = true },
            onChangePriority = onChangePriority,
            onDelete = { if (hasFood) showDeleteDialog = true else onDelete() },
        )
    }
}

@Composable
private fun StashMenu(
    stash: Stash,
    isFirst: Boolean,
    isLast: Boolean,
    onRename: () -> Unit,
    onChangePriority: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    @Composable
    fun Item(text: String, icon: ImageVector, onClick: () -> Unit) =
        DropdownMenuItem(
            text = { Text(text) },
            leadingIcon = { Icon(icon, contentDescription = null) },
            onClick = {
                expanded = false
                onClick()
            },
        )

    Box {
        IconButton(onClick = { expanded = true }, shapes = IconButtonDefaults.shapes()) {
            Icon(
                Icons.Outlined.MoreVert,
                stringResource(Res.string.action_named_stash_options, stash.name),
            )
        }
        DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                Item(stringResource(Res.string.action_rename_stash), Icons.Outlined.Edit, onRename)
                if (!isFirst)
                    Item(
                        stringResource(Res.string.action_move_up),
                        Icons.Outlined.KeyboardArrowUp,
                    ) {
                        onChangePriority(-1)
                    }
                if (!isLast)
                    Item(
                        stringResource(Res.string.action_move_down),
                        Icons.Outlined.KeyboardArrowDown,
                    ) {
                        onChangePriority(1)
                    }
                Item(stringResource(Res.string.action_delete), Icons.Outlined.Delete, onDelete)
            }
        }
    }
}

@Composable
private fun DeleteStashDialog(stash: Stash, onDismissRequest: () -> Unit, onDelete: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            Button(
                onClick = onDelete,
                shapes = ButtonDefaults.shapes(),
                colors =
                    ButtonDefaults.buttonColors(
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
            ) {
                Text(stringResource(Res.string.action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
        title = { Text(stringResource(Res.string.question_delete_stash, stash.name)) },
        text = { Text(stringResource(Res.string.description_delete_stash)) },
    )
}
