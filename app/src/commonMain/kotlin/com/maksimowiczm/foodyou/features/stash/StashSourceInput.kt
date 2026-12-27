package com.maksimowiczm.foodyou.features.stash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.AvailableQuantityTypesService
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.shared.ui.saveable.jsonSaver
import com.maksimowiczm.foodyou.shared.ui.utility.LocalFoodNameSelector
import com.maksimowiczm.foodyou.shared.ui.utility.headline
import com.maksimowiczm.foodyou.stash.domain.EntryStashes
import com.maksimowiczm.foodyou.stash.domain.StashSource
import com.maksimowiczm.foodyou.stash.domain.afterSaving
import com.maksimowiczm.foodyou.stash.domain.cook
import com.maksimowiczm.foodyou.stash.domain.preview
import foodyou.app.generated.resources.*
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** @property chosen the source picked for the [food], null when the user picked none. */
internal data class FoodFromStash(val food: MeasuredFoodSnapshot, val chosen: StashSource?)

/**
 * The foods saved together with an entry that take from the stashes before it: the new dishes that
 * were [cooked], and then the foods that were [eaten].
 */
internal data class SavedBefore(
    val cooked: List<MeasuredFoodSnapshot> = emptyList(),
    val eaten: List<FoodFromStash> = emptyList(),
)

/** The stashes after the foods [before] an entry took theirs. */
internal fun EntryStashes.after(
    before: SavedBefore,
    timeZone: TimeZone,
    entryOf: (MeasuredFoodSnapshot) -> FoodDiaryEntry,
): EntryStashes =
    before.eaten.fold(cook(before.cooked).after) { left, (food, chosen) ->
        left.afterSaving(entryOf(food), chosen, timeZone)
    }

/**
 * Shows which stash the diary entry takes its [food] from. Shows nothing when no stash has the
 * food.
 *
 * @param food the food with the amount in the form, null when that amount cannot be used.
 * @param savedEntry the entry before this edit, null for a new one.
 * @param chosen the source picked in this form, null when the user picked none.
 * @param onChoose gets null to go back to what happens without a pick.
 */
@Composable
internal fun StashSourceInput(
    food: MeasuredFoodSnapshot?,
    profileIds: List<ProfileId>,
    dateTime: LocalDateTime,
    savedEntry: FoodDiaryEntry?,
    chosen: StashSource?,
    onChoose: (StashSource?) -> Unit,
    modifier: Modifier = Modifier,
    savedBefore: SavedBefore = SavedBefore(),
) {
    val entryId = remember(savedEntry?.id) { savedEntry?.id ?: FoodDiaryEntryId() }
    val viewModel: StashSourceViewModel = koinViewModel { parametersOf(entryId) }
    val entryStashes = viewModel.entryStashes.collectAsStateWithLifecycle().value

    // Offering the food again after it was added would add it twice.
    var addedAgain by
        rememberSaveable(stateSaver = jsonSaver()) { mutableStateOf(emptySet<FoodSnapshotId>()) }

    if (food == null || entryStashes == null) return

    val preview =
        remember(entryStashes, savedEntry, food, profileIds, dateTime, chosen, savedBefore) {
            val timeZone = TimeZone.currentSystemDefault()
            fun entry(id: FoodDiaryEntryId, food: MeasuredFoodSnapshot) =
                FoodDiaryEntry(
                    id = id,
                    profileIds = profileIds.toSet(),
                    snapshot = food,
                    timestamp = dateTime.toInstant(timeZone),
                    mealId = null,
                )
            entryStashes
                .after(savedBefore, timeZone) { entry(FoodDiaryEntryId(), it) }
                .preview(
                    entry = entry(entryId, food),
                    saved = savedEntry,
                    chosen = chosen,
                    timeZone = timeZone,
                )
        }
    val notReturned = preview.notReturned.filterNot { it.id in addedAgain }
    if (preview.stashes.isEmpty() && notReturned.isEmpty()) return

    Column(modifier) {
        if (preview.stashes.isNotEmpty()) {
            Text(
                text = stringResource(Res.string.headline_take_from),
                style = MaterialTheme.typography.labelLarge,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // The ingredients of a recipe can come from several stashes at once.
                val combined =
                    listOf(null to preview.withoutPick, StashSource.Automatic to preview.automatic)
                        .filter { (_, stashes) -> stashes.size > 1 }
                        .map { (source, stashes) ->
                            source to stashes.joinToString(" + ") { it.name }
                        }
                val names = preview.stashes.map { StashSource.FromStash(it.id) to it.name }
                val none =
                    StashSource.NotFromStash to stringResource(Res.string.action_not_from_stash)
                (combined + names + none).forEach { (source, name) ->
                    FilterChip(
                        selected = source == preview.selected,
                        onClick = { onChoose(source.takeIf { it != preview.current }) },
                        label = { Text(name) },
                    )
                }
            }
        }
        if (preview.isShort)
            Text(
                text = stringResource(Res.string.warning_stash_has_less),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        if (notReturned.isNotEmpty())
            Text(
                text = stringResource(Res.string.description_used_up_food),
                style = MaterialTheme.typography.bodyMedium,
            )
        notReturned.forEach { key(it.id) { AddAgain(it, onAdded = { addedAgain += it.id }) } }
    }
}

@Composable
private fun AddAgain(food: MeasuredFoodSnapshot, onAdded: () -> Unit) {
    var showDialog by rememberSaveable { mutableStateOf(false) }

    TextButton(onClick = { showDialog = true }, shapes = ButtonDefaults.shapes()) {
        Text(
            stringResource(
                Res.string.action_add_named_food_to_stash,
                food.snapshot.headline(LocalFoodNameSelector.current),
            )
        )
    }

    if (showDialog) {
        val servingQuantity = food.quantity.servingQuantity
        val packageQuantity = food.quantity.packageQuantity
        AddToStashDialog(
            food = food.snapshot,
            servingQuantity = servingQuantity,
            packageQuantity = packageQuantity,
            types =
                AvailableQuantityTypesService.getAvailableTypes(
                    isLiquid = food.quantity.absoluteQuantity is AbsoluteQuantity.Volume,
                    servingQuantity = servingQuantity,
                    packageQuantity = packageQuantity,
                ),
            suggestions = emptyList(),
            initialQuantity = food.quantity.toQuantity(),
            onDismissRequest = { showDialog = false },
            onAdded = onAdded,
            offersIngredients = false,
        )
    }
}
