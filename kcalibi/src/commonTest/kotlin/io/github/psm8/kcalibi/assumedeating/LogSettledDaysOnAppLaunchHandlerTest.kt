package io.github.psm8.kcalibi.assumedeating

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.analytics.domain.AppLaunchedEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.TestScope

class LogSettledDaysOnAppLaunchHandlerTest {
    private val lunch = meal("Lunch", from = 12, until = 14)
    private val fixture = EatingFixture(lunch)
    private val mondayAt12 = instant("2026-01-05T12:30")

    private var time = mondayAt12 + 7.days
    private val clock =
        object : Clock {
            override fun now() = time
        }

    @Test
    fun appOpened8DaysLater_logsTheFood() = fixture.runConnectedTest {
        fixture.add(food("Salad", grams(300.0)), addedAt = mondayAt12)
        time = mondayAt12 + 8.days

        launchApp()

        assertEquals(1, fixture.logged().size)
    }

    @Test
    fun phoneSleptPastMidnightWithTheAppOpen_logsTheFoodWithinAMinute() = fixture.runConnectedTest {
        fixture.add(food("Salad", grams(300.0)), addedAt = mondayAt12)
        launchApp()
        assertEquals(0, fixture.logged().size)

        time += 19.hours
        testScheduler.advanceTimeBy(1.minutes)
        testScheduler.runCurrent()

        assertEquals(1, fixture.logged().size)
    }

    @Test
    fun loggingFails_tryAgainOnTheNextDay() = fixture.runConnectedTest {
        fixture.add(food("Salad", grams(300.0)), addedAt = mondayAt12)
        time = mondayAt12 + 8.days
        fixture.eventStore.isWriteFailing = true
        launchApp()
        assertEquals(0, fixture.logged().size)

        fixture.eventStore.isWriteFailing = false
        time += 1.days
        testScheduler.advanceTimeBy(1.minutes)
        testScheduler.runCurrent()

        assertEquals(1, fixture.logged().size)
    }

    private suspend fun TestScope.launchApp() {
        LogSettledDaysOnAppLaunchHandler(fixture.service, backgroundScope, Logger, clock)
            .handle(AppLaunchedEvent("1.0", time))
        testScheduler.runCurrent()
    }
}
