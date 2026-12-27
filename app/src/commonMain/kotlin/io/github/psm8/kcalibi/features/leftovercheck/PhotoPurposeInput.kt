package io.github.psm8.kcalibi.features.leftovercheck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toQuantityOrNull
import com.maksimowiczm.foodyou.features.photologging.ScalePhotoUiState
import com.maksimowiczm.foodyou.features.stash.StashPicker
import com.maksimowiczm.foodyou.photologging.domain.PhotoPurpose
import com.maksimowiczm.foodyou.shared.ui.utility.QuantityFormatter.stringResource
import com.maksimowiczm.foodyou.stash.domain.StashId
import foodyou.app.generated.resources.*
import io.github.psm8.kcalibi.assumedeating.PhotoMeaning
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.features.assumedeating.Choice
import io.github.psm8.kcalibi.features.assumedeating.rememberPurchaseUsePlan
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val PhotoPurpose.label: StringResource
    get() =
        when (this) {
            PhotoPurpose.Left -> Res.string.neutral_rest_was_eaten
            PhotoPurpose.Eaten -> Res.string.neutral_this_was_eaten
            PhotoPurpose.ThrownAway -> Res.string.neutral_this_was_thrown_away
            PhotoPurpose.New -> Res.string.action_add_as_new
        }

/**
 * Asks what the weight on a [photo] means. For new food also how long it lasts, which [onPurchase]
 * gets as soon as the answer is complete, and null while it is not.
 */
@Composable
internal fun PhotoPurposeInput(
    photo: ScalePhotoUiState,
    isMoreThanExpected: Boolean,
    onChoosePurpose: (PhotoPurpose) -> Unit,
    onChooseStash: (StashId) -> Unit,
    onPurchase: (Purchase?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val food = photo.food ?: return
    val meaning = photo.meaning ?: return

    Column(modifier) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                    PhotoPurpose.Left,
                    PhotoPurpose.Eaten,
                    PhotoPurpose.ThrownAway,
                    PhotoPurpose.New,
                )
                .forEach {
                    Choice(
                        isSelected = it == meaning.purpose,
                        label = stringResource(it.label),
                        onClick = { onChoosePurpose(it) },
                    )
                }
        }
        when (meaning.purpose) {
            PhotoPurpose.Eaten -> Unit
            PhotoPurpose.Left,
            PhotoPurpose.ThrownAway ->
                CheckedStash(photo, meaning, isMoreThanExpected, onChooseStash)
            PhotoPurpose.New -> {
                // Also without any stash, to say that one will be created.
                if (meaning.stashes.size != 1)
                    StashPicker(meaning.stashes, meaning.stash?.id, onChooseStash)
                key(food.snapshot.id) {
                    NewFoodInput(food.snapshot.id, photo.measuredFood, photo.purchase, onPurchase)
                }
            }
        }
    }
}

@Composable
private fun CheckedStash(
    photo: ScalePhotoUiState,
    meaning: PhotoMeaning,
    isMoreThanExpected: Boolean,
    onChooseStash: (StashId) -> Unit,
) {
    val stash = meaning.stash
    if (stash == null) {
        ErrorText(stringResource(Res.string.error_food_in_no_stash))
        return
    }
    if (meaning.stashes.size > 1) StashPicker(meaning.stashes, stash.id, onChooseStash)

    val expected = photo.amountType.toQuantityOrNull(meaning.expected?.grams) as? AbsoluteQuantity
    if (expected != null)
        Text(
            text =
                stringResource(
                    Res.string.neutral_stash_should_have,
                    stash.name,
                    expected.stringResource(),
                ),
            style = MaterialTheme.typography.bodyMedium,
        )
    if (isMoreThanExpected)
        ErrorText(
            stringResource(
                if (meaning.purpose == PhotoPurpose.Left) Res.string.warning_more_left_than_expected
                else Res.string.warning_stash_has_less
            )
        )
}

@Composable
private fun NewFoodInput(
    id: FoodSnapshotId,
    food: MeasuredFoodSnapshot?,
    purchase: FoodToAdd?,
    onPurchase: (Purchase?) -> Unit,
) {
    // The camera and the search replace the list, and the form with it.
    val before = remember { purchase }
    val usePlan =
        rememberPurchaseUsePlan { habits ->
            before?.let { it.useChoice.or(it.lastChoice) } ?: habits.choiceFor(id)
        } ?: return
    usePlan.Input(food)

    if (food == null) return
    val answer = usePlan.purchase(food).takeIf { usePlan.isCompleteFor(food) }
    LaunchedEffect(answer) { onPurchase(answer) }
}

@Composable
private fun ErrorText(text: String) =
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
    )
