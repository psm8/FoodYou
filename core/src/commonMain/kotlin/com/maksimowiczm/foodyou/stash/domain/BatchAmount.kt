@file:MustUseReturnValues

package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.grams
import kotlinx.serialization.Serializable

/**
 * An amount of the food in a batch: [packages], [servings] and [grams] added together. Packages and
 * servings have the size the batch has now, so a corrected size changes their weight and not the
 * grams. A batch added by weight holds and gives only grams, and ignores a corrected size.
 */
@Serializable
data class BatchAmount(
    val packages: Double = 0.0,
    val servings: Double = 0.0,
    val grams: Double = 0.0,
) {
    operator fun plus(other: BatchAmount) =
        BatchAmount(packages + other.packages, servings + other.servings, grams + other.grams)

    operator fun times(factor: Double) =
        BatchAmount(packages * factor, servings * factor, grams * factor)

    /** The weight in a batch that holds [batchQuantity]. */
    fun weightIn(batchQuantity: FoodSnapshotQuantity): Weight {
        val packageGrams = batchQuantity.packageSize?.grams ?: 0.0
        val servingGrams = batchQuantity.servingSize?.grams ?: 0.0
        return (packages * packageGrams + servings * servingGrams + grams).grams
    }

    /** This amount changed to [weight], with every part changed alike. */
    internal fun scaledTo(weight: Weight, batchQuantity: FoodSnapshotQuantity): BatchAmount {
        if (packages == 0.0 && servings == 0.0) return BatchAmount(grams = weight.grams)

        val current = weightIn(batchQuantity)
        // Half a package stays half a package, whatever rounding does to its weight.
        return if (current isAboutAsMuchAs weight) this else this * (weight / current)
    }

    /** This amount after [before] became [after]. Parts without a size any more turn into grams. */
    internal fun resized(before: FoodSnapshotQuantity, after: FoodSnapshotQuantity): BatchAmount {
        val withoutSize =
            BatchAmount(
                packages = if (after.packageSize == null) packages else 0.0,
                servings = if (after.servingSize == null) servings else 0.0,
            )
        return BatchAmount(
            packages = packages - withoutSize.packages,
            servings = servings - withoutSize.servings,
            grams = grams + withoutSize.weightIn(before).grams,
        )
    }
}

internal fun Iterable<BatchAmount>.sum(): BatchAmount = fold(BatchAmount()) { a, b -> a + b }

/** This quantity in a batch that holds [batchQuantity], as grams if that batch cannot count it. */
internal fun FoodSnapshotQuantity.amountIn(batchQuantity: FoodSnapshotQuantity): BatchAmount {
    val inGrams = BatchAmount(grams = absoluteQuantity.forceWeight().grams)
    return when (this) {
        is FoodSnapshotQuantity.Package ->
            if (batchQuantity.packageSize == null) inGrams else BatchAmount(packages = packages)
        is FoodSnapshotQuantity.Serving ->
            if (batchQuantity.servingSize == null) inGrams else BatchAmount(servings = servings)
        is FoodSnapshotQuantity.Weight -> inGrams
        is FoodSnapshotQuantity.Volume -> inGrams
    }
}

internal infix fun Weight.isAboutAsMuchAs(other: Weight): Boolean =
    !isShortage(grams - other.grams) && !isShortage(other.grams - grams)

/** Null when unknown, and in a batch added by weight, which does not count packages. */
private val FoodSnapshotQuantity.packageSize: Weight?
    get() = packageQuantity.sizeIn(this)

/** Null when unknown, and in a batch added by weight, which does not count servings. */
private val FoodSnapshotQuantity.servingSize: Weight?
    get() = servingQuantity.sizeIn(this)

private fun AbsoluteQuantity?.sizeIn(batchQuantity: FoodSnapshotQuantity): Weight? =
    this?.forceWeight()?.takeIf { batchQuantity.isCounted && it > 0.grams }

/** Whether the amount is a number of packages or servings. */
private val FoodSnapshotQuantity.isCounted: Boolean
    get() = this is FoodSnapshotQuantity.Package || this is FoodSnapshotQuantity.Serving
