package io.github.psm8.kcalibi.assumedeating

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.analytics.domain.AppLaunchedEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCreatedEntryEvent
import java.util.TimeZone
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

/** Only on the JVM, where a test can change the zone of the device. */
class TimeZoneChangeTest {
    private val original = TimeZone.getDefault()

    @AfterTest fun tearDown() = TimeZone.setDefault(original)

    @Test
    fun zoneChangedAfterAdding_keepsThePortionOnItsDayAndMeal() = runTest {
        val breakfast = meal("Breakfast", from = 0, until = 9)
        val dinner = meal("Dinner", from = 16, until = 19)
        val fixture = EatingFixture(breakfast, dinner)
        fixture.setUp()

        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Warsaw"))
        fixture.add(
            food("Salad", grams(300.0)),
            addedAt = Instant.parse("2026-01-10T16:00:00Z"),
        )
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))

        val portions =
            fixture.service.observePortions(fixture.first.id, LocalDate(2026, 1, 10)).first()
        assertEquals(listOf(dinner.id), portions.map { it.mealId })
    }

    @Test
    fun flownEastIntoTheNextDayWithTheAppOpen_logsTheFoodOfTheOldDay() = runTest {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Warsaw"))
        val fixture = EatingFixture(meal("Dinner", from = 16, until = 19))
        fixture.setUp()
        fixture.add(food("Salad", grams(300.0)), addedAt = Instant.parse("2026-01-05T16:00:00Z"))
        val clock =
            object : Clock {
                override fun now() = Instant.parse("2026-01-12T20:00:00Z")
            }
        fun entries() =
            fixture.eventStore.writes.flatten().count { it is FoodDiaryEntryCreatedEntryEvent }

        LogOldDaysOnAppLaunchHandler(fixture.service, backgroundScope, Logger, clock)
            .handle(AppLaunchedEvent("1.0", clock.now()))
        testScheduler.runCurrent()
        assertEquals(0, entries())

        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        testScheduler.advanceTimeBy(1.minutes)
        testScheduler.runCurrent()

        assertEquals(1, entries())
    }
}
