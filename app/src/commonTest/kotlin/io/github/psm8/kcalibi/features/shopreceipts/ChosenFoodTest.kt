package io.github.psm8.kcalibi.features.shopreceipts

import com.maksimowiczm.foodyou.common.domain.WeightUnit
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.Quantity
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milligrams
import com.maksimowiczm.foodyou.common.domain.milliliters
import com.maksimowiczm.foodyou.userproduct.domain.toSnapshot
import io.github.psm8.kcalibi.capabilities.foodtoadd.foodToAdd
import io.github.psm8.kcalibi.capabilities.foodtoadd.withQuantityOrNull
import io.github.psm8.kcalibi.shopreceipts.Barcode
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import io.github.psm8.kcalibi.shopreceipts.Money
import io.github.psm8.kcalibi.shopreceipts.ProductMatch
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.ReceiptLine
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineId
import io.github.psm8.kcalibi.shopreceipts.Shop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ChosenFoodTest {
    private val yoghurt = ownYoghurt.toSnapshot()
    private val pack = 400.grams.toAbsoluteQuantity()

    @Test
    fun onePack_followsThePackSizeOfTheFood_andAnotherAmountIsKept() {
        assertEquals(null, match(PackageQuantity(1.0)).pieceQuantity)
        assertEquals(800.grams.toAbsoluteQuantity(), match(PackageQuantity(2.0)).pieceQuantity)
        assertEquals(pack, match(PackageQuantity(1.0)).packageQuantity)
        assertEquals(null, match(PackageQuantity(2.0), isWeighed = true).pieceQuantity)
    }

    @Test
    fun ownProduct_startsWithTheFoodThatWasFoundAndTheEnteredPackSize() {
        val public =
            TrackedLeafFoodSnapshot(
                id = FoodSnapshotId.OpenFoodFacts("5900000000001"),
                name = FoodName(fallback = "Skyr"),
                brand = "Dairy",
                image = null,
                nutritionFacts = yoghurt.nutritionFacts,
            )
        val found = ProductMatch.Food(public, null, pack, 330.milliliters.toAbsoluteQuantity())

        val product = line(barcode = null, found).toOwnProduct()

        assertEquals("Skyr" to "Dairy", product.name.fallback to product.brand)
        assertEquals("5900000000001", product.barcode?.value)
        assertEquals(yoghurt.nutritionFacts, product.nutritionFacts)
        assertEquals<AbsoluteQuantity?>(
            330.milliliters.toAbsoluteQuantity(),
            product.packageQuantity,
        )
        assertTrue(product.isLiquid)
    }

    @Test
    fun ownProduct_ofAnUnknownLine_startsWithWhatTheReceiptSays() {
        val product = line("5900000000002", found = null).toOwnProduct()

        assertEquals("Printed name", product.name.fallback)
        assertEquals("5900000000002", product.barcode?.value)
        assertEquals(NutritionFacts(), product.nutritionFacts)
        // It could become the barcode of another product elsewhere.
        assertEquals(null, line("1234567", found = null).toOwnProduct().barcode)
    }

    @Test
    fun ownProduct_hasOnlySizesTheFormKnows() {
        fun packOf(size: AbsoluteQuantity) =
            line(null, ProductMatch.Food(yoghurt, null, size)).toOwnProduct().packageQuantity

        val pack = assertIs<AbsoluteQuantity.Weight>(packOf(500.milligrams.toAbsoluteQuantity()))
        assertEquals(WeightUnit.Grams, pack.weight.unit)
        assertEquals(0.5.grams, pack.weight)
        assertEquals(null, packOf(0.grams.toAbsoluteQuantity()))
    }

    private fun match(quantity: Quantity, isWeighed: Boolean = false): ProductMatch.Food {
        val food = foodToAdd(yoghurt, null, pack, isLiquid = false).snapshot
        return checkNotNull(food.withQuantityOrNull(quantity)).toProductMatch(isWeighed)
    }

    private fun line(barcode: String?, found: ProductMatch.Food?) =
        LineUiState(
            ReceiptLineId(ReceiptId(Shop.Biedronka, "1"), 0),
            ReceiptLine(
                number = 0,
                name = "Printed name",
                barcode = barcode?.let(::Barcode),
                amount = 1.0,
                isWeighed = false,
                price = Money(100),
                discount = Money(0),
            ),
            LineOutcome.NoFood,
            found,
        )
}
