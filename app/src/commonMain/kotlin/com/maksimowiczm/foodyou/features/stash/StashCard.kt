package com.maksimowiczm.foodyou.features.stash

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.QuantityFormatter.stringResource
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.Stash
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource

private const val RECENT_BATCHES = 3

@Immutable
data class StashCardUiState(val stashes: List<Stash>, val recentBatches: List<RecentBatch>)

/** [stashName] is null when there is only one stash. */
@Immutable data class RecentBatch(val batch: Batch, val stashName: String?)

/** Null when there is no stash, so there is no card. [batches] are oldest first. */
fun stashCardUiState(stashes: List<Stash>, batches: List<Batch>): StashCardUiState? {
    if (stashes.isEmpty()) return null

    val names = stashes.associate { it.id to it.name }
    val recentBatches =
        batches
            .filter { it.stashId in names }
            .takeLast(RECENT_BATCHES)
            .reversed()
            .map { RecentBatch(it, names[it.stashId].takeIf { stashes.size > 1 }) }
    return StashCardUiState(stashes, recentBatches)
}

@Composable
fun StashCard(
    state: StashCardUiState,
    contentPadding: PaddingValues,
    onOpen: () -> Unit,
    onAddFood: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onOpen,
        modifier = modifier.padding(contentPadding).fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(bottom = 8.dp)) {
            Row(
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.headline_stashes),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(
                        text = state.stashes.joinToString { it.name },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (state.recentBatches.isNotEmpty())
                    FilledTonalIconButton(
                        onClick = onAddFood,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = stringResource(Res.string.action_add_to_stash),
                        )
                    }
            }
            if (state.recentBatches.isEmpty()) EmptyStash(onAddFood)
            state.recentBatches.forEach { RecentBatchListItem(it) }
        }
    }
}

@Composable
private fun EmptyStash(onAddFood: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(Res.string.neutral_no_food_in_stashes))
        FilledTonalButton(
            onClick = onAddFood,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            Text(stringResource(Res.string.action_add_food))
        }
    }
}

@Composable
private fun RecentBatchListItem(recentBatch: RecentBatch) {
    val (batch, stashName) = recentBatch

    ListItem(
        headlineContent = {
            Text(
                text = batch.snapshot.snapshot.headline(LocalFoodNameSelector.current),
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
            )
        },
        supportingContent = stashName?.let { { Text(it) } },
        trailingContent = { Text(batch.amountLeft.stringResource()) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}
