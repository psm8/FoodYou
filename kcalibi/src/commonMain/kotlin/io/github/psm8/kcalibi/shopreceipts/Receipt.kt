package io.github.psm8.kcalibi.shopreceipts

import kotlin.jvm.JvmInline

/**
 * One purchase, as the shop's loyalty account shows it.
 *
 * @property date as the shop writes it.
 * @property deposits bottle deposits paid, less those returned.
 */
data class Receipt(
    val date: String?,
    val lines: List<ReceiptLine>,
    val deposits: Money,
    val total: Money,
) {
    val sum: Money
        get() = Money(lines.sumOf { it.price.grosze - it.discount.grosze } + deposits.grosze)

    val addsUp: Boolean
        get() = sum == total
}

/**
 * @property amount in kilograms when [isWeighed], otherwise in pieces.
 * @property price of the whole amount, before [discount].
 * @property discount never negative.
 */
data class ReceiptLine(
    val name: String,
    val barcode: Barcode?,
    val amount: Double,
    val isWeighed: Boolean,
    val price: Money,
    val discount: Money,
)

@JvmInline value class Money(val grosze: Long)

@JvmInline
value class Barcode(val code: String) {
    /** Whether it is a number of the shop, which means nothing in a public database. */
    val isOfShop: Boolean
        get() =
            code.length < SHORTEST_PUBLIC_CODE ||
                code.startsWith('2') ||
                !code.all { it in '0'..'9' }

    private companion object {
        /** The length of EAN-8. */
        const val SHORTEST_PUBLIC_CODE = 8
    }
}
