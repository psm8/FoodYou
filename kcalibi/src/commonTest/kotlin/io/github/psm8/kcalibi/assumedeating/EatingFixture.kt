package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.AccountCommand
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.common.domain.Language
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealPlanCommand
import com.maksimowiczm.foodyou.stash.application.StashService
import kotlin.time.Instant

/** The services assumed eating needs, wired as in the app but on fakes. */
internal class EatingFixture(private vararg val meals: Meal) {
    val first = profile("First")
    val second = profile("Second")

    val eventStore = FakeEventStore()
    private val notifier = InMemoryEventNotifier()
    val stashService = StashService(eventStore, notifier, FakeBatchRepository())
    val mealPlanService = MealPlanService(eventStore, notifier)
    private val accountService = AccountService(eventStore, notifier)
    val service =
        AssumedEatingService(eventStore, notifier, stashService, mealPlanService, accountService)

    suspend fun setUp() {
        mealPlanService.handle(MealPlanCommand.Initialize(Language.English, meals.toList()))
        accountService.handle(AccountCommand.AddProfile(first))
        accountService.handle(AccountCommand.AddProfile(second))
    }

    suspend fun add(vararg foods: MeasuredFoodSnapshot, addedAt: Instant) =
        service.addFoods(
            foods.map { Purchase(it, lastChoice = ChosenPlan()) },
            stashId = null,
            addedAt,
        )

    private fun profile(name: String) =
        Profile(
            name = name,
            avatar = Profile.Avatar.Predefined(Profile.Avatar.Predefined.Variant.Man),
        )
}
