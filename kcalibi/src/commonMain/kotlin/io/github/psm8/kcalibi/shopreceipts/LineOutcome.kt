package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.grams
import io.github.psm8.kcalibi.stash.domain.BatchId
import io.github.psm8.kcalibi.stash.domain.isAddable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** What became of a receipt line. */
sealed interface LineOutcome {
    /** Not looked up yet, or not successfully. */
    data object Waiting : LineOutcome

    data object BoughtBeforeConnecting : LineOutcome

    /** Without a barcode, or with a number that only the shop knows. */
    data object NoPublicBarcode : LineOutcome

    data object NotFood : LineOutcome

    data object Returned : LineOutcome

    /**
     * What a barcode led to. Stored under fixed names, like the events. See ADR-0003.
     *
     * The food and pack size of [Added] and [NotMine] are the product match of the barcode.
     */
    @Serializable sealed interface Decided : LineOutcome

    /** @property food as it was bought, also when some of it was eaten since. */
    @Serializable
    @SerialName("added")
    data class Added(val batchId: BatchId, val food: MeasuredFoodSnapshot) : Decided

    /**
     * @property left what taking it back adds. Not all of [food] when some was eaten and logged
     *   before, and null when all was.
     */
    @Serializable
    @SerialName("not-mine")
    data class NotMine(
        val food: MeasuredFoodSnapshot,
        @Transient val left: MeasuredFoodSnapshot? = food,
    ) : Decided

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
