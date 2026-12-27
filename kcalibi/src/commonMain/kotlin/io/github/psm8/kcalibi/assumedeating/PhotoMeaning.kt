@file:MustUseReturnValues

package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.photologging.domain.PhotoPurpose
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.food

/**
 * What a scale photo of a known food says about the stashes.
 *
 * @property stashes the ones the user can choose from: those that have the food, or all for new
 *   food. Empty for eaten food, whose diary entry has a stash source.
 * @property stash the chosen one, or else the first that has the food, or else the first.
 * @property expected how much of the food the [stash] should have, null when it has none.
 */
data class PhotoMeaning(
    val purpose: PhotoPurpose,
    val stashes: List<Stash>,
    val stash: Stash?,
    val expected: Weight?,
)

/**
 * What the user chose, or else what the photo most likely means. On a leftover check that is what
 * is left of a food in any stash, and new food otherwise. Without a check the food was eaten.
 *
 * @param stashes by priority.
 * @param batches the ones with food left.
 */
fun photoMeaning(
    food: FoodSnapshotId,
    chosenPurpose: PhotoPurpose?,
    chosenStashId: StashId?,
    isLeftoverCheck: Boolean,
    stashes: List<Stash>,
    batches: List<Batch>,
): PhotoMeaning {
    val gramsByStash =
        batches
            .filter { it.snapshot.id.food == food.food }
            .groupBy { it.stashId }
            .mapValues { (_, ofFood) ->
                ofFood.sumOf { it.amountLeft.absoluteQuantity.forceWeight().grams }
            }
    val withFood = stashes.filter { it.id in gramsByStash }
    val purpose =
        when {
            chosenPurpose != null -> chosenPurpose
            !isLeftoverCheck -> PhotoPurpose.Eaten
            withFood.isEmpty() -> PhotoPurpose.New
            else -> PhotoPurpose.Left
        }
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
    return PhotoMeaning(purpose, choices, stash, expected = gramsByStash[stash?.id]?.grams)
}
