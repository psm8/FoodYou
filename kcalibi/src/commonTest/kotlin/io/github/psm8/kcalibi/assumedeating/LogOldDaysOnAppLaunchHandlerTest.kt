package io.github.psm8.kcalibi.assumedeating

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.analytics.domain.AppLaunchedEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCreatedEntryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class LogOldDaysOnAppLaunchHandlerTest {
    private val lunch = meal("Lunch", from = 12, until = 14)
    private val fixture = EatingFixture(lunch)
    private val mondayAt12 =
        LocalDateTime(2026, 1, 5, 12, 30).toInstant(TimeZone.currentSystemDefault())

    private var time = mondayAt12 + 7.days
    private val clock =
        object : Clock {
            override fun now() = time
        }

    @Test
    fun appOpened8DaysLater_logsTheFood() = runTest {
        fixture.setUp()
        fixture.add(food("Salad", grams(300.0)), addedAt = mondayAt12)
        time = mondayAt12 + 8.days

        launchApp()

        assertEquals(1, entries())
    }

    @Test
    fun phoneSleptPastMidnightWithTheAppOpen_logsTheFoodWithinAMinute() = runTest {
        fixture.setUp()
        fixture.add(food("Salad", grams(300.0)), addedAt = mondayAt12)
        launchApp()
        assertEquals(0, entries())

        time += 19.hours
        testScheduler.advanceTimeBy(1.minutes)
        testScheduler.runCurrent()

        assertEquals(1, entries())
    }

    @Test
    fun loggingFails_tryAgainOnTheNextDay() = runTest {
        fixture.setUp()
        fixture.add(food("Salad", grams(300.0)), addedAt = mondayAt12)
        time = mondayAt12 + 8.days
        fixture.eventStore.isWriteFailing = true
        launchApp()
        assertEquals(0, entries())

        fixture.eventStore.isWriteFailing = false
        time += 1.days
        testScheduler.advanceTimeBy(1.minutes)
        testScheduler.runCurrent()

        assertEquals(1, entries())
    }

    private suspend fun TestScope.launchApp() {
        LogOldDaysOnAppLaunchHandler(fixture.service, backgroundScope, Logger, clock)
            .handle(AppLaunchedEvent("1.0", time))
        testScheduler.runCurrent()
    }

    private fun entries() =
        fixture.eventStore.writes.flatten().count { it is FoodDiaryEntryCreatedEntryEvent }
}
