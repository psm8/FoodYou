package io.github.psm8.kcalibi.dailygoal

import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.kilocalories
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import io.github.psm8.kcalibi.assumedeating.FakeEventStore
import io.github.psm8.kcalibi.assumedeating.instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

class DailyGoalServiceTest {
    private val service = DailyGoalService(FakeEventStore(), InMemoryEventNotifier())
    private val today = LocalDate(2026, 1, 10)

    @Test
    fun goalOfOneProfile_isNotTheGoalOfAnother() = runTest {
        val first = ProfileId()
        val second = ProfileId()

        service.setGoal(first, 2000.kilocalories, at = instant("2026-01-10T12:00"))

        assertEquals(2000.kilocalories, service.observeGoals(first).first().goalOn(today))
        assertNull(service.observeGoals(second).first().goalOn(today))
    }
}
