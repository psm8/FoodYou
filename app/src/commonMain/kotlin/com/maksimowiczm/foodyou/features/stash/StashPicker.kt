package com.maksimowiczm.foodyou.features.stash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource

/** [selectedId], or the first stash when nothing is chosen. Null when no stash exists. */
internal fun List<Stash>.selectedOrFirst(selectedId: String?): StashId? =
    (find { it.id.value.toString() == selectedId } ?: firstOrNull())?.id

@Composable
internal fun StashPicker(
    stashes: List<Stash>,
    selectedId: StashId?,
    onSelect: (StashId) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (stashes.isEmpty()) Text(stringResource(Res.string.description_first_stash), modifier)
    else
        FlowRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            stashes.forEach { stash ->
                FilterChip(
                    selected = stash.id == selectedId,
                    onClick = { onSelect(stash.id) },
                    label = { Text(stash.name) },
                )
            }
        }
}
