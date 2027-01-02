package io.github.psm8.kcalibi.shopreceipts

import kotlin.math.absoluteValue
import kotlin.math.roundToLong
import kotlin.time.Instant
import kotlinx.datetime.DateTimeArithmeticException
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// The shop sends many more fields, among them the card and the cashier.
internal val biedronkaJson = Json { ignoreUnknownKeys = true }

/** Null for an unknown form. Not logged, because the message quotes the [answer]. */
internal inline fun <reified T> Json.decodeOrNull(answer: String): T? =
    try {
        decodeFromString<T>(answer)
    } catch (_: IllegalArgumentException) {
        null
    }

/**
 * Null when the app does not know the form of the [answer]. Ported from ha-lidl-app, see
 * THIRD_PARTY_NOTICES.md.
 */
internal fun readBiedronkaReceipt(answer: String): Receipt? =
    try {
        biedronkaJson.decodeFromString<ReceiptNetwork>(answer).toReceipt()
    } catch (_: IllegalArgumentException) {
        // Not logged, because the message quotes the receipt.
        null
    } catch (_: DateTimeArithmeticException) {
        // The date is too far away.
        null
    }

@Serializable
private class ReceiptNetwork(
    val date: String,
    @SerialName("total_price") val total: JsonPrimitive,
    val items: List<LineNetwork>,
    @SerialName("sold_returnable_packagings_value") val depositsPaid: JsonPrimitive? = null,
    @SerialName("collected_returnable_packagings_value")
    val depositsReturned: JsonPrimitive? = null,
) {
    fun toReceipt(): Receipt {
        val (depositLines, lines) = items.withIndex().partition { it.value.isDeposit }
        val deposits =
            if (depositLines.isEmpty())
                depositsPaid.toGrosze() - depositsReturned.toGrosze().absoluteValue
            else depositLines.sumOf { it.value.total.toGrosze() }
        return Receipt(
            date = date.toShopTime(),
            lines = lines.map { (number, line) -> line.toLine(number) },
            deposits = Money(deposits),
            total = Money(total.toNumber().toGrosze()),
        )
    }
}

@Serializable
private class LineNetwork(
    val name: String,
    val ean: JsonPrimitive? = null,
    val quantity: JsonPrimitive? = null,
    @SerialName("measure_unit") val unit: String? = null,
    @SerialName("total_price_without_discount") val price: JsonPrimitive? = null,
    @SerialName("total_discount") val discount: JsonPrimitive? = null,
    @SerialName("total_price") val total: JsonPrimitive? = null,
) {
    /** Not a product that only mentions its deposit, such as "Coca-Cola z kaucją". */
    val isDeposit: Boolean
        get() =
            name.contains("kaucj", ignoreCase = true) &&
                (quantity == null ||
                    price == null ||
                    listOf("kaucj", "zwrot").any { name.trim().startsWith(it, ignoreCase = true) })

    fun toLine(number: Int) =
        ReceiptLine(
            number = number,
            name = name.trim(),
            barcode = ean?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let(::Barcode),
            amount = requireNotNull(quantity) { "No quantity" }.toNumber(),
            isWeighed = unit.equals("KG", ignoreCase = true),
            price = Money(requireNotNull(price) { "No price" }.toNumber().toGrosze()),
            discount = Money(discount.toGrosze().absoluteValue),
        )
}

internal val SHOP_TIME_ZONE = TimeZone.of("Europe/Warsaw")

private val OFFSET_WITHOUT_COLON = Regex("""([+-]\d{2})(\d{2})$""")

private fun String.toShopTime(): LocalDateTime =
    Instant.parseOrNull(replace(OFFSET_WITHOUT_COLON, "$1:$2"))?.toLocalDateTime(SHOP_TIME_ZONE)
        // Without an offset it is the time in the shop already. Read up to the seconds.
        ?: LocalDateTime.parse(take(19))

/** Zero when the shop left the field out. */
private fun JsonPrimitive?.toGrosze(): Long =
    if (this?.contentOrNull == null) 0 else toNumber().toGrosze()

/** Numbers can be texts, with a comma. */
private fun JsonPrimitive.toNumber(): Double =
    requireNotNull(content.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }) {
        "Not a number"
    }

private fun Double.toGrosze(): Long = (this * 100).roundToLong()
