package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.AccountCommand
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.common.domain.Language
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.MealPlanCommand
import com.maksimowiczm.foodyou.stash.application.StashService
import java.util.TimeZone
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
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
        val eventStore = FakeEventStore()
        val notifier = InMemoryEventNotifier()
        val mealPlanService = MealPlanService(eventStore, notifier)
        val accountService = AccountService(eventStore, notifier)
        val stashService = StashService(eventStore, notifier, FakeBatchRepository())
        val service =
            AssumedEatingService(eventStore, stashService, mealPlanService, accountService)
        val breakfast = meal("Breakfast", from = 0, until = 9)
        val dinner = meal("Dinner", from = 16, until = 19)
        val profile =
            Profile(
                name = "Me",
                avatar = Profile.Avatar.Predefined(Profile.Avatar.Predefined.Variant.Man),
            )
        mealPlanService.handle(
            MealPlanCommand.Initialize(Language.English, listOf(breakfast, dinner))
        )
        accountService.handle(AccountCommand.AddProfile(profile))

        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Warsaw"))
        service.addFoods(
            listOf(food("Salad", grams(300.0))),
            stashId = null,
            addedAt = Instant.parse("2026-01-10T16:00:00Z"),
        )
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))

        val portions = service.observePortions(profile.id, LocalDate(2026, 1, 10)).first()
        assertEquals(listOf(dinner.id), portions.map { it.mealId })
    }
}
