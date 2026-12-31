package io.github.psm8.kcalibi.stash.domain

import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlin.time.Instant

sealed interface BatchCommand {
    data class Add(
        val id: BatchId,
        val stashId: StashId,
        val snapshot: MeasuredFoodSnapshot,
        val addedAt: Instant,
    ) : BatchCommand

    /** Sets everything the diary entry has taken from the batch to [taken]. */
    data class SetTaken(val diaryEntryId: FoodDiaryEntryId, val taken: TakenFood) : BatchCommand

    /** Makes [amountLeft] what is left. [reason] is stored only when the amount goes down. */
    data class Correct(
        val amountLeft: FoodSnapshotQuantity,
        val reason: StashCorrectionReason,
    ) : BatchCommand

    /** Follows an edited [food]. A size that is null or zero is unknown. */
    data class ChangeFood(
        val food: FoodSnapshot,
        val servingQuantity: AbsoluteQuantity?,
        val packageQuantity: AbsoluteQuantity?,
    ) : BatchCommand

    /** Holds [food] as if that had been added. An amount that was corrected stays. */
    data class ReplaceFood(val food: MeasuredFoodSnapshot) : BatchCommand

    data class Move(val stashId: StashId) : BatchCommand

    /** Removes the batch for good, also when it is used up. Diary entries keep what they took. */
    data object Remove : BatchCommand
}
