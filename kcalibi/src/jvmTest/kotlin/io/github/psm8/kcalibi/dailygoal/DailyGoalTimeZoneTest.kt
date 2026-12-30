package io.github.psm8.kcalibi.dailygoal

import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.kilocalories
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import io.github.psm8.kcalibi.assumedeating.FakeEventStore
import java.util.TimeZone
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

/** Only on the JVM, where a test can change the zone of the device. */
class DailyGoalTimeZoneTest {
    private val original = TimeZone.getDefault()

    @AfterTest fun tearDown() = TimeZone.setDefault(original)

    @Test
    fun zoneChangedAfterLoweringTheGoal_everyDayKeepsItsGoal() = runTest {
        val service = DailyGoalService(FakeEventStore(), InMemoryEventNotifier())
        val profile = ProfileId()

        // In Tokyo it is already January 11.
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        service.setGoal(profile, 2200.kilocalories, Instant.parse("2026-01-05T12:00:00Z"))
        service.setGoal(profile, 2000.kilocalories, Instant.parse("2026-01-10T20:00:00Z"))
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Warsaw"))

        val goals = service.observeGoals(profile).first()
        assertEquals(2200.kilocalories, goals.goalOn(LocalDate(2026, 1, 10)))
        assertEquals(2000.kilocalories, goals.goalOn(LocalDate(2026, 1, 11)))
    }
}
