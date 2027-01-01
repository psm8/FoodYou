package io.github.psm8.kcalibi.shopreceipts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDateTime

/** All receipts here are made up. */
class BiedronkaReceiptReaderTest {
    @Test
    fun read_piecesWithDiscountAndWeighedGoods_hasTheirAmountsAndAddsUp() {
        val receipt =
            read(
                total = "9.0",
                """{"name": " Milk ", "ean": "5900000000001", "quantity": 2, "measure_unit": "SZT",
                    "total_price_without_discount": 6.0, "total_discount": 1.0, "total_price": 5.0}""",
                """{"name": "Apples", "ean": "", "quantity": 0.5, "measure_unit": "kg",
                    "total_price_without_discount": 4.0, "total_discount": 0.0, "total_price": 4.0}""",
            )

        assertEquals(
            listOf(
                ReceiptLine(
                    number = 0,
                    "Milk",
                    Barcode("5900000000001"),
                    2.0,
                    isWeighed = false,
                    price = Money(600),
                    discount = Money(100),
                ),
                ReceiptLine(
                    number = 1,
                    "Apples",
                    null,
                    0.5,
                    isWeighed = true,
                    price = Money(400),
                    discount = Money(0),
                ),
            ),
            receipt?.lines,
        )
        assertEquals(true, receipt.addsUp)
    }

    @Test
    fun read_depositLines_areNoLinesButCount() {
        val receipt =
            read(
                total = "3.3",
                """{"name": "Kaucja za butelkę", "quantity": 1, "total_price": 0.5,
                    "total_price_without_discount": 0.5}""",
                line(price = "3.0"),
                """{"name": "KAUCJA zwrot", "total_price": -0.3}""",
                """{"name": "Butelka kaucja", "total_price": 0.1}""",
            )

        // The number is its place among all that the shop sent.
        assertEquals(listOf("Bread" to 1), receipt?.lines?.map { it.name to it.number })
        assertEquals(Money(30), receipt?.deposits)
        assertEquals(true, receipt.addsUp)
    }

    @Test
    fun read_productWithADepositInItsName_staysAProduct() {
        fun named(name: String) =
            """{"name": "$name", "quantity": 1, "total_price_without_discount": 3.0}"""
        val receipt =
            read(
                total = "8.5",
                named("Coca-Cola z kaucją"),
                named("WODA BEZ KAUCJI"),
                named("Sok 1l kaucja"),
                """{"name": "Zwrot kaucji", "quantity": 1, "total_price": -0.5,
                    "total_price_without_discount": -0.5}""",
            )

        assertEquals(
            listOf("Coca-Cola z kaucją", "WODA BEZ KAUCJI", "Sok 1l kaucja"),
            receipt?.lines?.map { it.name },
        )
        assertEquals(true, receipt.addsUp)
    }

    @Test
    fun read_depositsOnlyInTheSummary_count() {
        for (returned in listOf("0.4", "-0.4")) {
            val receipt =
                readBiedronkaReceipt(
                    """{"date": "$DATE", "total_price": 3.6, "items": [${line(price = "3.0")}],
                    "sold_returnable_packagings_value": 1.0,
                    "collected_returnable_packagings_value": $returned}"""
                )

            assertEquals(Money(60), receipt?.deposits)
            assertEquals(true, receipt.addsUp)
        }
    }

    @Test
    fun read_totalOneGroszOff_doesNotAddUp() {
        assertEquals(false, read(total = "3.01", line(price = "3.0")).addsUp)
    }

    @Test
    fun read_negativeDiscountAndNumbersAsText_areUnderstood() {
        val receipt = read(total = "\"2,50\"", line(price = "\"3,00\"", discount = "\"-0,50\""))

        assertEquals(Money(50), receipt?.lines?.single()?.discount)
        assertEquals(true, receipt.addsUp)
    }

    @Test
    fun read_priceThatIsNotExactInBinary_isRounded() {
        assertEquals(Money(29), read(total = "0.29", line(price = "0.29"))?.lines?.single()?.price)
    }

    @Test
    fun read_unknownForm_isNoReceiptInsteadOfAWrongOne() {
        assertEquals(null, readBiedronkaReceipt("<html>Welcome</html>"))
        assertEquals(null, readBiedronkaReceipt("""{"date": "$DATE", "total_price": 3.0}"""))
        assertEquals(null, read(total = "3.0", line(price = "\"free\"")))
        assertEquals(null, read(total = "3.0", """{"name": "Bread", "quantity": 1}"""))
    }

    @Test
    fun read_lineWithoutQuantity_isNoReceiptInsteadOfOnePiece() {
        assertEquals(
            null,
            read(total = "3.0", """{"name": "Bread", "total_price_without_discount": 3.0}"""),
        )
    }

    @Test
    fun read_date_isTheTimeInTheShopWhateverTheForm() {
        val noon = LocalDateTime(2026, 7, 1, 12, 0)

        assertEquals(noon, dateOf("2026-07-01T10:00:00Z"))
        assertEquals(noon, dateOf("2026-07-01T12:00:00+02:00"))
        assertEquals(noon, dateOf("2026-07-01T10:00:00+0000"))
        assertEquals(noon, dateOf("2026-07-01T12:00:00"))
    }

    @Test
    fun read_noDateOrInAnUnknownForm_isNoReceipt() {
        assertEquals(null, dateOf("yesterday"))
        assertEquals(null, dateOf("+1000000000-01-01T00:00:00Z"))
        assertEquals(null, readBiedronkaReceipt("""{"total_price": 3.0, "items": []}"""))
    }

    private fun dateOf(text: String) =
        readBiedronkaReceipt("""{"date": "$text", "total_price": 0, "items": []}""")?.date

    /** How to tell that no line, discount or deposit was missed or misread. */
    private val Receipt?.addsUp: Boolean?
        get() = this?.let { lines.sumOf { it.paid.grosze } + deposits.grosze == total.grosze }

    private fun line(price: String, discount: String = "0") =
        """{"name": "Bread", "quantity": 1, "total_price_without_discount": $price, "total_discount": $discount}"""

    private fun read(total: String, vararg lines: String) =
        readBiedronkaReceipt(
            """{"date": "$DATE", "total_price": $total, "items": [${lines.joinToString()}]}"""
        )

    private companion object {
        const val DATE = "2026-01-10T10:00:00Z"
    }
}
