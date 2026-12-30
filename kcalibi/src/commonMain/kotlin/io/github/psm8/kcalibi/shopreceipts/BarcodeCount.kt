package io.github.psm8.kcalibi.shopreceipts

/**
 * How many food lines lead by barcode to a food.
 *
 * @property open lines whose barcode has not been looked up, or whose lookup failed. The other
 *   numbers are final only when there are none.
 */
data class BarcodeCount(
    val foodLines: Int,
    val withCalories: Int,
    val withCaloriesAndPackSize: Int,
    val failed: Int,
    val open: Int,
) {
    val percentWithCalories: Int
        get() = percent(withCalories)

    val percentWithCaloriesAndPackSize: Int
        get() = percent(withCaloriesAndPackSize)

    /** Rounded down, so that 69.9% does not look like the 70% it takes to go on. */
    private fun percent(lines: Int) = if (foodLines == 0) 0 else lines * 100 / foodLines
}

fun countBarcodes(
    foodLines: List<ReceiptLine>,
    results: Map<Barcode, BarcodeResult>,
): BarcodeCount {
    val found = foodLines.mapNotNull { results[it.barcode] as? BarcodeResult.Found }
    return BarcodeCount(
        foodLines = foodLines.size,
        withCalories = found.count { it.hasCalories },
        withCaloriesAndPackSize = found.count { it.hasCalories && it.hasPackSize },
        failed = foodLines.count { results[it.barcode] == BarcodeResult.Failed },
        open = foodLines.count { it.barcode?.isOpen(results) == true },
    )
}

/** Each barcode once, without those of the shop and those already answered. */
fun barcodesToLookUp(
    foodLines: List<ReceiptLine>,
    results: Map<Barcode, BarcodeResult>,
): Set<Barcode> = foodLines.mapNotNull { it.barcode }.filter { it.isOpen(results) }.toSet()

private fun Barcode.isOpen(results: Map<Barcode, BarcodeResult>): Boolean {
    val result = results[this]
    return !isOfShop && (result == null || result == BarcodeResult.Failed)
}
