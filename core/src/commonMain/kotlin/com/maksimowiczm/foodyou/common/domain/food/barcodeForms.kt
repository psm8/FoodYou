package com.maksimowiczm.foodyou.common.domain.food

/**
 * [barcode] and the other way to write it, if there is one: a 12-digit UPC-A code is the same as
 * the 13-digit EAN-13 code with a leading zero, and scanners and databases use either.
 */
fun barcodeForms(barcode: String): List<String> =
    when {
        barcode.length == 12 -> listOf(barcode, "0$barcode")
        barcode.length == 13 && barcode.startsWith('0') -> listOf(barcode, barcode.drop(1))
        else -> listOf(barcode)
    }
