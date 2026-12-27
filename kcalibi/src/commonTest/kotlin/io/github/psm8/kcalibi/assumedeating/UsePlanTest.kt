package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.stash.domain.BatchId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone

class UsePlanTest {
    @Test
    fun addedAroundMidnight_startsOnTheLocalDay() {
        assertStart("2026-01-10T23:59", addedAt = "2026-01-10T22:59:00Z")
        assertStart("2026-01-11T00:00", addedAt = "2026-01-10T23:00:00Z")
    }

    @Test
    fun addedAroundTheChangeToSummerTime_startsAtTheTimeOnTheClock() {
        // 02:00 became 03:00.
        assertStart("2026-03-29T01:59", addedAt = "2026-03-29T00:59:00Z")
        assertStart("2026-03-29T03:00", addedAt = "2026-03-29T01:00:00Z")
    }

    private fun assertStart(expected: String, addedAt: String) {
        val id = BatchId()
        val warsaw = TimeZone.of("Europe/Warsaw")
        val command = UsePlanCommand.Create(id, Instant.parse(addedAt), warsaw)

        assertEquals(
            listOf(UsePlanCreatedEvent(id, LocalDateTime.parse(expected))),
            usePlanDecider.decide(command, null),
        )
    }
}
