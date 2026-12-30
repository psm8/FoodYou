package io.github.psm8.kcalibi.shopreceipts

import kotlin.jvm.JvmInline
import kotlinx.datetime.LocalDateTime

/**
 * One purchase, as the shop's loyalty account shows it.
 *
 * @property date when it was paid by the clock in the shop. Null when the app cannot read it.
 * @property deposits bottle deposits paid, less those returned.
 */
data class Receipt(
    val date: LocalDateTime?,
    val lines: List<ReceiptLine>,
    val deposits: Money,
    val total: Money,
)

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
) {
    val paid: Money
        get() = Money(price.grosze - discount.grosze)
}

@JvmInline value class Money(val grosze: Long)

@JvmInline value class Barcode(val code: String)
