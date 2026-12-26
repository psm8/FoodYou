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
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.stash.domain.Stash
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/** The name of a stash and what can be done with it. */
@Composable
internal fun StashHeader(
    stash: Stash,
    isFirst: Boolean,
    isLast: Boolean,
    onRename: () -> Unit,
    onChangePriority: (Int) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
            onRename = onRename,
            onChangePriority = onChangePriority,
            onDelete = onDelete,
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
    var expanded by remember { mutableStateOf(false) }

    @Composable
    fun Item(text: String, icon: ImageVector, onClick: () -> Unit) =
        DropdownMenuItem(
            text = { Text(text) },
            leadingIcon = { Icon(icon, contentDescription = null) },
            onClick = {
                // A second tap while the menu closes must not do it again.
                if (expanded) {
                    expanded = false
                    onClick()
                }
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
