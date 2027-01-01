package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantityUpdateService
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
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

    data object Bag : LineOutcome

    data object Returned : LineOutcome

    /**
     * The user took back that it is not theirs, but all of it was gone before.
     *
     * @property food as the line showed it before.
     */
    data class NothingLeft(val food: MeasuredFoodSnapshot) : LineOutcome

    /** It counts no calories until the user says what the product is. */
    sealed interface Unmatched : LineOutcome

    /** What a product match led to. Stored under fixed names, like the events. See ADR-0003. */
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

    /** The user said that the product is not food. */
    @Serializable @SerialName("not-food") data object NotFood : Decided

    /** Without a barcode, or with a number that only the shop knows. */
    @Serializable @SerialName("no-public-barcode") data object NoPublicBarcode : Decided, Unmatched

    @Serializable @SerialName("no-food") data object NoFood : Decided, Unmatched

    @Serializable
    @SerialName("no-calories")
    data class NoCalories(val found: ProductMatch.Food) : Decided, Unmatched

    @Serializable
    @SerialName("no-pack-size")
    data class NoPackSize(val found: ProductMatch.Food) : Decided, Unmatched
}

/**
 * What the line becomes with this [match], which is null when nothing was found for it.
 *
 * @param needsConfirmation whether the user decides instead of [isNotMine].
 * @param batchId for the food when it is added.
 */
internal fun ReceiptLine.decide(
    match: ProductMatch?,
    isNotMine: Boolean,
    needsConfirmation: Boolean,
    batchId: BatchId,
): LineOutcome.Decided {
    val found =
        when (match) {
            null ->
                return if (publicBarcode == null) LineOutcome.NoPublicBarcode
                else LineOutcome.NoFood
            ProductMatch.NotFood -> return LineOutcome.NotFood
            is ProductMatch.Food -> match
        }
    if (found.food.nutritionFacts.energy.value == null) return LineOutcome.NoCalories(found)

    val food = foodOf(found) ?: return LineOutcome.NoPackSize(found)
    return when {
        needsConfirmation -> LineOutcome.Unconfirmed(food)
        isNotMine -> LineOutcome.NotMine(food)
        else -> LineOutcome.Added(batchId, food)
    }
}

/** The whole amount bought, or null when nobody knows what one piece holds. */
internal fun ReceiptLine.foodOf(match: ProductMatch.Food): MeasuredFoodSnapshot? {
    val bought =
        when {
            isWeighed -> (amount * 1000).grams.toAbsoluteQuantity()
            match.pieceQuantity != null -> match.pieceQuantity * amount
            match.packageQuantity != null -> PackageQuantity(amount)
            else -> return null
        }
    val quantity: FoodSnapshotQuantity =
        FoodSnapshotQuantityUpdateService.map(
            bought,
            match.servingQuantity,
            match.packageQuantity,
        )
    return if (quantity.isAddable) MeasuredFoodSnapshot(match.food, quantity) else null
}
