package io.github.psm8.kcalibi.packaging

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import com.maksimowiczm.foodyou.stash.domain.negligibleWeight

/**
 * Packaging that a weight on a scale photo can include.
 *
 * @property isSeen whether the photo server saw it. Otherwise nobody knows, because the photo was
 *   not read.
 * @property weight null when no packaging weight is stored for the food.
 * @property foodWeight what is left for the food, null when that is nothing.
 */
data class PackagingOnScale(
    val isSeen: Boolean,
    val weight: Weight?,
    val isSubtracted: Boolean,
    val foodWeight: Weight?,
)

/**
 * Null when the photo shows no packaging. A weight the user typed can be without it already, so it
 * is only subtracted from what was read, unless the user chose otherwise.
 *
 * @param shown the weight with everything on the scale.
 * @param recognition null when the photo was not read.
 * @param isSubtractionChosen null when the user did not choose.
 */
fun packagingOnScale(
    shown: Weight,
    recognition: Recognition?,
    packagingWeight: Weight?,
    isSubtractionChosen: Boolean?,
): PackagingOnScale? {
    if (recognition?.hasPackaging == false) return null
    val subtracted = packagingWeight.takeIf {
        isSubtractionChosen ?: (recognition?.weight == shown)
    }
    return PackagingOnScale(
        isSeen = recognition != null,
        weight = packagingWeight,
        isSubtracted = subtracted != null,
        foodWeight = if (subtracted == null) shown else shown.withoutOrNull(subtracted),
    )
}

private fun Weight.withoutOrNull(packaging: Weight): Weight? =
    if (this > packaging + negligibleWeight) this - packaging else null
