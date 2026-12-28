package io.github.psm8.kcalibi.features.stash

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maksimowiczm.foodyou.capabilities.foodtoadd.measuredFoodOrNull
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.Quantity
import com.maksimowiczm.foodyou.common.domain.food.amount
import com.maksimowiczm.foodyou.common.domain.food.type
import com.maksimowiczm.foodyou.features.diary.AddFoodDiaryEntryUiState
import io.github.psm8.kcalibi.stash.domain.StashSource

/** The stash source on the form of a new diary entry. */
@Composable
internal fun AddDiaryEntryStashSource(
    food: FoodSnapshot,
    quantity: Quantity,
    servingQuantity: AbsoluteQuantity?,
    packageQuantity: AbsoluteQuantity?,
    diaryState: AddFoodDiaryEntryUiState.Ready,
    onChoose: (StashSource?) -> Unit,
) {
    StashSourceInput(
        food =
            measuredFoodOrNull(
                food = food,
                amount = quantity.amount,
                type = quantity.type,
                servingQuantity = servingQuantity,
                packageQuantity = packageQuantity,
            ),
        profileIds = diaryState.selectedProfileIds,
        dateTime = diaryState.selectedDateTime,
        savedEntry = null,
        chosen = diaryState.chosenStashSource,
        onChoose = onChoose,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}
