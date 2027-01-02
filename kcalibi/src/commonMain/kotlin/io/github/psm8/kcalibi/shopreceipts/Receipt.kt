package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.domain.food.barcodeForms
import kotlin.jvm.JvmInline
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable

/**
 * One purchase, as the shop's loyalty account shows it.
 *
 * @property date when it was paid by the clock in the shop.
 * @property deposits bottle deposits paid, less those returned.
 */
data class Receipt(
    val date: LocalDateTime,
    val lines: List<ReceiptLine>,
    val deposits: Money,
    val total: Money,
)

/**
 * @property number its place among all that the shop sent on the receipt, also what is no line. So
 *   it stays the same when a later version of the app tells lines from the rest in another way.
 * @property amount in kilograms when [isWeighed], otherwise in pieces.
 * @property price of the whole amount, before [discount].
 * @property discount never negative.
 */
data class ReceiptLine(
    val number: Int,
    val name: String,
    val barcode: Barcode?,
    val amount: Double,
    val isWeighed: Boolean,
    val price: Money,
    val discount: Money,
) {
    val paid: Money
        get() = Money(price.grosze - discount.grosze)

    /** Null also for a code that only the shop knows. */
    val publicBarcode: Barcode?
        get() = barcode?.takeUnless { it.isOfShop }

    /** The shop does not mark bags, so they are told by the first word of their name. */
    internal val isBag: Boolean
        get() = BAGS.any { name.startsWith(it, ignoreCase = true) }

    private companion object {
        val BAGS = listOf("torba ", "reklamówka", "reklamowka")
    }
}

@JvmInline value class Money(val grosze: Long)

@Serializable
@JvmInline
value class Barcode(val code: String) {
    /** The same for both ways to write the barcode of a product. */
    internal val longestForm: Barcode
        get() = Barcode(barcodeForms(code).maxBy { it.length })

    /** Whether it is a number of the shop, which means nothing in a public database. */
    internal val isOfShop: Boolean
        get() =
            code.length < SHORTEST_PUBLIC_CODE ||
                code.startsWith('2') ||
                !code.all { it in '0'..'9' }

    private companion object {
        /** EAN-8 is the shortest one. */
        const val SHORTEST_PUBLIC_CODE = 8
    }
}
