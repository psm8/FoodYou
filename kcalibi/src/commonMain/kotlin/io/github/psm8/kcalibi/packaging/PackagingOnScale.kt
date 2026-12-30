package io.github.psm8.kcalibi.packaging

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.stash.domain.negligibleWeight

/**
 * The packaging a weight on a scale photo can include.
 *
 * @property shown the weight with everything on the scale, null when it is not known.
 * @property isSeen whether the photo server saw packaging. False also when the photo was not read.
 * @property weight what the empty pack weighs, null when that is not known.
 * @property isSubtractionChosen null when the user did not choose.
 */
data class PackagingOnScale(
    val shown: Weight?,
    val isSeen: Boolean,
    val weight: Weight?,
    val isSubtractionChosen: Boolean?,
) {
    /** Only packaging that was seen is subtracted, unless the user chose otherwise. */
    val isSubtracted: Boolean = weight != null && (isSubtractionChosen ?: isSeen)

    /** What is left for the food, null when that is nothing or not known. */
    val foodWeight: Weight? =
        if (isSubtracted && weight != null) shown?.withoutOrNull(weight) else shown

    /** Whether nothing would be left for the food, so that one of the weights must be wrong. */
    val isTooHeavy: Boolean = shown != null && foodWeight == null

    /** Whether the weight shown probably includes packaging of unknown weight. */
    val isIncluded: Boolean = isSeen && weight == null && shown != null
}

private fun Weight.withoutOrNull(packaging: Weight): Weight? =
    if (this > packaging + negligibleWeight) this - packaging else null
