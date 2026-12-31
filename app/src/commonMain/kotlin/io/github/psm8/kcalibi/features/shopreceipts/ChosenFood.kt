package io.github.psm8.kcalibi.features.shopreceipts

import androidx.compose.runtime.*
import com.maksimowiczm.foodyou.common.domain.WeightUnit
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.userproduct.domain.UserProduct
import com.maksimowiczm.foodyou.userproduct.domain.UserProductBarcode
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import io.github.psm8.kcalibi.capabilities.foodtoadd.FoodToAdd
import io.github.psm8.kcalibi.shopreceipts.ProductMatch

/** The [food] the user chose for the [line], before they said what one piece holds. */
@Immutable internal data class ChosenFood(val line: LineUiState, val food: FoodToAdd)

/**
 * The match for a product of which one piece is this food in this amount. Weighed goods take the
 * weight from the receipt.
 */
internal fun MeasuredFoodSnapshot.toProductMatch(isWeighed: Boolean): ProductMatch.Food {
    val isOnePackage = quantity.toQuantity() == PackageQuantity(1.0)
    return ProductMatch.Food(
        food = snapshot,
        servingQuantity = quantity.servingQuantity,
        packageQuantity = quantity.packageQuantity,
        pieceQuantity = quantity.absoluteQuantity.takeUnless { isWeighed || isOnePackage },
    )
}

/**
 * What the form for an own product starts with: the food found for the line, or only what the
 * receipt says when there is none.
 */
internal fun LineUiState.toOwnProduct(): UserProduct {
    val food = food?.food
    val packageQuantity = this.food?.let { it.pieceQuantity ?: it.packageQuantity }
    val barcode = line.publicBarcode?.code ?: (food?.id as? FoodSnapshotId.OpenFoodFacts)?.barcode
    return UserProduct(
        id = UserProductId(),
        name = food?.name ?: FoodName(fallback = line.name.ifBlank { "?" }),
        brand = food?.brand?.takeIf { it.isNotBlank() },
        barcode =
            barcode?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.let(::UserProductBarcode),
        note = null,
        image = null,
        nutritionFacts = food?.nutritionFacts ?: NutritionFacts(),
        servingQuantity = this.food?.servingQuantity?.inUnitOfTheForm(),
        packageQuantity = packageQuantity?.inUnitOfTheForm(),
        isLiquid = packageQuantity is AbsoluteQuantity.Volume,
    )
}

/** The form knows no milligrams, and a size of zero means that it is unknown. */
private fun AbsoluteQuantity.inUnitOfTheForm(): AbsoluteQuantity? =
    when {
        forceWeight() <= 0.grams -> null
        this is AbsoluteQuantity.Weight && weight.unit !in FORM_UNITS ->
            weight.inUnit(WeightUnit.Grams).toAbsoluteQuantity()
        else -> this
    }

private val FORM_UNITS = setOf(WeightUnit.Grams, WeightUnit.Ounces)
