package com.maksimowiczm.foodyou.features.stash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/** Moves the batch as soon as a stash is tapped. The one it is in is shown as selected. */
@Composable
internal fun MoveBatchDialog(
    batch: Batch,
    stashes: List<Stash>,
    onDismissRequest: () -> Unit,
    onMove: (StashId) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(onClick = onDismissRequest, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
        title = { Text(stringResource(Res.string.action_move_to_another_stash)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(batch.snapshot.snapshot.headline(LocalFoodNameSelector.current))
                StashPicker(stashes = stashes, selectedId = batch.stashId, onSelect = onMove)
            }
        },
    )
}
