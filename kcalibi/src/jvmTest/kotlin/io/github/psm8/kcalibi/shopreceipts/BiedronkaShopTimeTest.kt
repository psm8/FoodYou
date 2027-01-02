package io.github.psm8.kcalibi.shopreceipts

import java.util.TimeZone
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDateTime

class BiedronkaShopTimeTest {
    private val zoneOfThisComputer = TimeZone.getDefault()

    @AfterTest fun tearDown() = TimeZone.setDefault(zoneOfThisComputer)

    @Test
    fun read_dateOnAPhoneAbroad_isStillTheTimeInTheShop() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))

        val receipt =
            readBiedronkaReceipt(
                """{"date": "2026-07-01T10:00:00Z", "total_price": 0, "items": []}"""
            )

        assertEquals(LocalDateTime(2026, 7, 1, 12, 0), receipt?.date)
    }
}
