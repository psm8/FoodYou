@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.photologging.domain.PhotoPurpose
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId

/**
 * The purpose of a scale photo and the stash it is about.
 *
 * @property stashes the ones the user can choose from: those that have the food, or all for new
 *   food. Empty for eaten food, whose diary entry has a stash source.
 * @property stash the chosen one, or else the first that has the food, or else the first.
 */
data class PurposeAndStash(
    val purpose: PhotoPurpose,
    val stashes: List<Stash>,
    val stash: Stash?,
)

/**
 * What the user chose, or else what the photo most likely means: what is left of a food in any
 * stash, and new food otherwise.
 *
 * @param stashes by priority.
 * @param batches the ones with food left.
 */
fun purposeAndStash(
    food: FoodSnapshotId,
    chosenPurpose: PhotoPurpose?,
    chosenStashId: StashId?,
    stashes: List<Stash>,
    batches: List<Batch>,
): PurposeAndStash {
    val withFood = stashes.filter { stash -> batches.any { it.isOf(stash.id, food) } }
    val purpose = chosenPurpose ?: if (withFood.isEmpty()) PhotoPurpose.New else PhotoPurpose.Left
    val choices =
        when (purpose) {
            PhotoPurpose.Eaten -> emptyList()
            PhotoPurpose.Left,
            PhotoPurpose.ThrownAway -> withFood
            PhotoPurpose.New -> stashes
        }
    val stash =
        choices.find { it.id == chosenStashId }
            ?: choices.find { it in withFood }
            ?: choices.firstOrNull()
    return PurposeAndStash(purpose, choices, stash)
}
