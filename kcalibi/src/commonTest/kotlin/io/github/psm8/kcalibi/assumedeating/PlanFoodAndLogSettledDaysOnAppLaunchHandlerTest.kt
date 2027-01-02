package io.github.psm8.kcalibi.assumedeating

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.analytics.domain.AppLaunchedEvent
import io.github.psm8.kcalibi.stash.addFoods
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class PlanFoodAndLogSettledDaysOnAppLaunchHandlerTest {
    private val lunch = meal("Lunch", from = 12, until = 14)
    private val fixture = EatingFixture(lunch)
    private val mondayAt12 = instant("2026-01-05T12:30")

    private var time = mondayAt12 + 7.days
    private val clock = testClock { time }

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

    @Test
    fun appOpenedWithFoodWithoutAUsePlan_assumesItFromThatDay() = fixture.runConnectedTest {
        fixture.stashService.addFoods(listOf(food("Rice", grams(700.0))), null, mondayAt12)

        launchApp()

        assertEquals((12..18).toList(), fixture.portions().map { it.date.day })
    }

    @Test
    fun profileCreatedAfterTheLaunch_foodIsAssumedFromTheNextDay() = runTest {
        fixture.addMeals()
        fixture.stashService.addFoods(listOf(food("Rice", grams(700.0))), null, mondayAt12)
        launchApp()
        fixture.addProfiles()

        time += 1.days
        testScheduler.advanceTimeBy(1.minutes)
        testScheduler.runCurrent()

        assertEquals((13..19).toList(), fixture.portions().map { it.date.day })
    }

    @Test
    fun planningFails_stillLogsTheSettledDays() = fixture.runConnectedTest {
        fixture.add(food("Salad", grams(300.0)), addedAt = mondayAt12)
        fixture.stashService.addFoods(listOf(food("Rice", grams(700.0))), null, mondayAt12)
        time = mondayAt12 + 8.days
        // The first write is the use plan of the rice.
        fixture.eventStore.isKilledAfterWrite = true

        launchApp()

        assertEquals(1, fixture.logged().size)
    }

    private suspend fun TestScope.launchApp() {
        PlanFoodAndLogSettledDaysOnAppLaunchHandler(fixture.service, backgroundScope, Logger, clock)
            .handle(AppLaunchedEvent("1.0", time))
        testScheduler.runCurrent()
    }
}
