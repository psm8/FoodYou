package io.github.psm8.kcalibi.features.shopreceipts

import io.github.psm8.kcalibi.shopreceipts.Money
import kotlin.math.absoluteValue

/** Such as 5.09 zł. */
internal fun Money.text(): String {
    val sign = if (grosze < 0) "-" else ""
    val zlote = grosze.absoluteValue / 100
    val rest = (grosze.absoluteValue % 100).toString().padStart(2, '0')
    return "$sign$zlote.$rest zł"
}
