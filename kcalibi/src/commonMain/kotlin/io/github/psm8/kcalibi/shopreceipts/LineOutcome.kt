package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import io.github.psm8.kcalibi.stash.domain.BatchId
import io.github.psm8.kcalibi.stash.domain.isAddable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What became of a receipt line. */
sealed interface LineOutcome {
    /** The barcode is not looked up yet, or not successfully, for this reason. */
    enum class NotLookedUp : LineOutcome {
        BeingLookedUp,
        OpenFoodFactsOff,
        TriedAgainLater,
    }

    data object BoughtBeforeConnecting : LineOutcome

    /** Without a barcode, or with a number that only the shop knows. */
    data object NoPublicBarcode : LineOutcome

    data object NotFood : LineOutcome

    data object Returned : LineOutcome

    /**
     * The user took back that it is not theirs, but all of it was gone before.
     *
     * @property food as the line showed it before.
     */
    data class NothingLeft(val food: MeasuredFoodSnapshot) : LineOutcome

    /**
     * What a barcode led to. Stored under fixed names, like the events. See ADR-0003.
     *
     * The food and pack size of [Added] and [NotMine] are the product match of the barcode.
     */
    @Serializable sealed interface Decided : LineOutcome

    /** @property food as it was added, also when some of it was eaten since. */
    @Serializable
    @SerialName("added")
    data class Added(val batchId: BatchId, val food: MeasuredFoodSnapshot) : Decided

    /** @property food as the line showed it before, or as it was bought. */
    @Serializable
    @SerialName("not-mine")
    data class NotMine(val food: MeasuredFoodSnapshot) : Decided

    /**
     * Not added, because the user has not confirmed the line yet.
     *
     * @property food as it was found.
     */
    @Serializable
    @SerialName("unconfirmed")
    data class Unconfirmed(val food: MeasuredFoodSnapshot) : Decided

    @Serializable @SerialName("no-food") data object NoFood : Decided

    @Serializable @SerialName("no-calories") data class NoCalories(val food: FoodSnapshot) : Decided

    @Serializable
    @SerialName("no-pack-size")
    data class NoPackSize(val food: FoodSnapshot) : Decided
}

/**
 * What the line becomes with the food that its barcode leads to, or null when there is none.
 *
 * @param batchId for the food when it is added.
 */
internal fun ReceiptLine.decide(
    found: FoundFood?,
    isNotMine: Boolean,
    batchId: BatchId,
): LineOutcome.Decided {
    if (found == null) return LineOutcome.NoFood
    if (found.food.nutritionFacts.energy.value == null) return LineOutcome.NoCalories(found.food)

    val quantity =
        quantityOf(found)?.takeIf { it.isAddable } ?: return LineOutcome.NoPackSize(found.food)
    val food = MeasuredFoodSnapshot(found.food, quantity)
    return if (isNotMine) LineOutcome.NotMine(food) else LineOutcome.Added(batchId, food)
}

/** What the line is instead until the user confirms it. */
internal fun LineOutcome.Decided.untilConfirmed(): LineOutcome.Decided =
    when (this) {
        is LineOutcome.Added -> LineOutcome.Unconfirmed(food)
        is LineOutcome.NotMine -> LineOutcome.Unconfirmed(food)
        else -> this
    }

private fun ReceiptLine.quantityOf(found: FoundFood): FoodSnapshotQuantity? =
    if (isWeighed)
        FoodSnapshotQuantity.Weight(
            (amount * 1000).grams,
            found.servingQuantity,
            found.packageQuantity,
        )
    else
        found.packageQuantity?.let {
            FoodSnapshotQuantity.Package(amount, found.servingQuantity, it)
        }
