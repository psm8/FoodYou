package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What a receipt line is a purchase of. Each kind is stored under its own fixed name, so a number
 * of one shop is never taken for a barcode or for a number of another shop. See ADR-0003.
 */
@Serializable
sealed interface ShopProduct {
    @Serializable @SerialName("barcode") data class Public(val barcode: Barcode) : ShopProduct

    @Serializable
    @SerialName("shop-number")
    data class Numbered(val shop: Shop, val number: String) : ShopProduct

    /** For a line without any code. */
    @Serializable
    @SerialName("printed-name")
    data class Named(val shop: Shop, val name: String) : ShopProduct
}

internal fun ReceiptLine.productIn(shop: Shop): ShopProduct =
    publicBarcode?.let { ShopProduct.Public(it.longestForm) }
        ?: barcode?.let { ShopProduct.Numbered(shop, it.code) }
        ?: ShopProduct.Named(shop, name)

/** What the user or a barcode said a shop's product is. Stored under fixed names. See ADR-0003. */
@Serializable
sealed interface ProductMatch {
    /**
     * @property servingQuantity null when unknown, like [packageQuantity].
     * @property pieceQuantity what one bought piece holds when that is not one package of the food.
     * @property isByBarcode whether the barcode chose the food, so that an own product with the
     *   barcode takes its place, also when the user entered its size.
     */
    @Serializable
    @SerialName("food")
    data class Food(
        val food: FoodSnapshot,
        val servingQuantity: AbsoluteQuantity?,
        val packageQuantity: AbsoluteQuantity?,
        val pieceQuantity: AbsoluteQuantity? = null,
        val isByBarcode: Boolean = false,
    ) : ProductMatch {
        /** Whether it is the user's own product or recipe, which can change or be deleted. */
        val isOwn: Boolean
            get() = food.isOwn
    }

    @Serializable @SerialName("not-food") data object NotFood : ProductMatch
}

internal val FoodSnapshot.isOwn: Boolean
    get() = id is FoodSnapshotId.UserProduct || id is FoodSnapshotId.UserRecipe
