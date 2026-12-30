package io.github.psm8.kcalibi.shopreceipts

import kotlin.test.Test
import kotlin.test.assertEquals

class BarcodeCountTest {
    private val complete = line("5900000000001")
    private val withoutPackSize = line("5900000000002")
    private val withoutCalories = line("5900000000003")
    private val unknown = line("5900000000004")
    private val failed = line("5900000000005")
    private val notLookedUp = line("5900000000006")
    private val ofShop = line("2900000000007")
    private val withoutBarcode = line(null)

    private val results =
        mapOf(
            complete.barcode!! to BarcodeResult.Found(hasCalories = true, hasPackSize = true),
            withoutPackSize.barcode!! to
                BarcodeResult.Found(hasCalories = true, hasPackSize = false),
            withoutCalories.barcode!! to
                BarcodeResult.Found(hasCalories = false, hasPackSize = true),
            unknown.barcode!! to BarcodeResult.NotFound,
            failed.barcode!! to BarcodeResult.Failed,
        )

    @Test
    fun countBarcodes_everyKindOfLine_keepsOpenOnesApartFromThoseNotFound() {
        val lines =
            listOf(
                complete,
                complete,
                withoutPackSize,
                withoutCalories,
                unknown,
                failed,
                notLookedUp,
                ofShop,
                withoutBarcode,
            )

        assertEquals(
            BarcodeCount(
                foodLines = 9,
                withCalories = 3,
                withCaloriesAndPackSize = 2,
                failed = 1,
                open = 2,
            ),
            countBarcodes(lines, results),
        )
    }

    @Test
    fun percentWithCalories_justBelow70_isNotRoundedUp() {
        val lines = List(16) { complete } + List(7) { unknown }

        assertEquals(69, countBarcodes(lines, results).percentWithCalories)
        assertEquals(0, countBarcodes(emptyList(), results).percentWithCalories)
    }

    @Test
    fun barcodesToLookUp_repeatedAnsweredAndShopCodes_leavesOnlyOpenOnesOnce() {
        val lines =
            listOf(
                notLookedUp,
                notLookedUp,
                failed,
                complete,
                unknown,
                ofShop,
                line("4011"),
                line("59000000/0001"),
                withoutBarcode,
            )

        assertEquals(
            setOf(notLookedUp.barcode, failed.barcode),
            barcodesToLookUp(lines, results),
        )
    }

    @Test
    fun barcodesToLookUp_publicCodesShorterThan13Digits_areIncluded() {
        val lines = listOf(line("59000001"), line("590000000001"))

        assertEquals(lines.map { it.barcode }.toSet(), barcodesToLookUp(lines, results))
    }

    private fun line(code: String?) =
        ReceiptLine(
            "Food",
            code?.let(::Barcode),
            1.0,
            isWeighed = false,
            price = Money(100),
            discount = Money(0),
        )
}
