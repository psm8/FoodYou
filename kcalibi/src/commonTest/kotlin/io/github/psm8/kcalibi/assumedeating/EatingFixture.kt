package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.AccountCommand
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.common.domain.Language
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.common.event.subscribe
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCompositionRepository
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCreatedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryMealRepository
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlanCommand
import io.github.psm8.kcalibi.stash.FakeBatchRepository
import io.github.psm8.kcalibi.stash.application.StashFoodDiarySynchronizer
import io.github.psm8.kcalibi.stash.application.StashService
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

/** The services assumed eating needs, wired as in the app but on fakes. */
internal class EatingFixture(
    private vararg val meals: Meal,
    val eventStore: FakeEventStore = FakeEventStore(),
    private val batches: FakeBatchRepository = FakeBatchRepository(),
    private val notifier: InMemoryEventNotifier = InMemoryEventNotifier(),
) {
    val first = profile("First")
    val second = profile("Second")

    val stashService = StashService(eventStore, notifier, batches)
    val mealPlanService = MealPlanService(eventStore, notifier)
    private val accountService = AccountService(eventStore, notifier)
    val diaryService = FoodDiaryService(eventStore, notifier, NoReferences, NoReferences)
    val service =
        AssumedEatingService(
            eventStore,
            notifier,
            stashService,
            mealPlanService,
            accountService,
            diaryService,
        )

    /** The app after it was killed and opened again. */
    fun reopened() = EatingFixture(*meals, eventStore = eventStore, batches = batches)

    /** Makes the stash follow the diary. */
    fun TestScope.connectDiary() {
        val _ =
            notifier.subscribe(
                backgroundScope,
                StashFoodDiarySynchronizer(stashService, diaryService),
            )
        testScheduler.runCurrent()
    }

    /** Runs [block] after [setUp], with the stash following the diary. */
    fun runConnectedTest(block: suspend TestScope.() -> Unit) = runTest {
        setUp()
        connectDiary()
        block()
    }

    suspend fun setUp() {
        addMeals()
        addProfiles()
    }

    suspend fun addMeals() =
        mealPlanService.handle(MealPlanCommand.Initialize(Language.English, meals.toList()))

    suspend fun addProfiles() {
        accountService.handle(AccountCommand.AddProfile(first))
        accountService.handle(AccountCommand.AddProfile(second))
    }

    suspend fun add(vararg foods: MeasuredFoodSnapshot, addedAt: Instant) =
        service.addFoods(
            foods.map { Purchase(it, lastChoice = ChosenPlan()) },
            stashId = null,
            addedAt,
        )

    /** The assumed portions of January 2026. */
    suspend fun portions(): List<AssumedPortion> {
        val profile = checkNotNull(accountService.observe().first()).profiles.first()
        return (1..31).flatMap {
            service.observePortions(profile.id, LocalDate(2026, 1, it)).first()
        }
    }

    /** The diary entries created so far. */
    fun logged() = eventStore.writes.flatten().filterIsInstance<FoodDiaryEntryCreatedEntryEvent>()

    private object NoReferences :
        FoodDiaryEntryCompositionRepository, FoodDiaryEntryMealRepository {
        override suspend fun findEntriesUsing(id: FoodSnapshotId.Tracked) =
            emptyList<FoodDiaryEntryId>()

        override suspend fun saveReferences(
            id: FoodDiaryEntryId,
            trackedIds: Set<FoodSnapshotId.Tracked>,
        ) = Unit

        override suspend fun removeReferences(id: FoodDiaryEntryId) = Unit

        override suspend fun findEntriesUsing(mealId: MealId) = emptyList<FoodDiaryEntryId>()

        override suspend fun saveReference(diaryEntryId: FoodDiaryEntryId, mealId: MealId) = Unit

        override suspend fun removeReference(entryId: FoodDiaryEntryId) = Unit
    }

    private fun profile(name: String) =
        Profile(
            name = name,
            avatar = Profile.Avatar.Predefined(Profile.Avatar.Predefined.Variant.Man),
        )
}
