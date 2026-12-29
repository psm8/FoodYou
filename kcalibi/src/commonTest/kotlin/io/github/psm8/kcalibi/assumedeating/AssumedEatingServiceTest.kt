package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.AccountCommand
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.common.domain.Language
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.MealPlanCommand
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.BatchAddedEvent
import com.maksimowiczm.foodyou.stash.domain.StashCreatedEvent
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class AssumedEatingServiceTest {
    private val monday = LocalDate(2026, 1, 5)
    private val mondayAt17 =
        LocalDateTime(2026, 1, 5, 17, 0).toInstant(TimeZone.currentSystemDefault())
    private val lunch = meal("Lunch", from = 12, until = 14)
    private val dinner = meal("Dinner", from = 16, until = 19)
    private val first = profile("First")
    private val second = profile("Second")

    private val pancakes = food("Pancakes", servings(10.0))
    private val pasta = food("Pasta", grams(1000.0))

    private val eventStore = FakeEventStore()
    private val notifier = InMemoryEventNotifier()
    private val stashService = StashService(eventStore, notifier, FakeBatchRepository())
    private val mealPlanService = MealPlanService(eventStore, notifier)
    private val accountService = AccountService(eventStore, notifier)
    private val service =
        AssumedEatingService(eventStore, stashService, mealPlanService, accountService)

    @Test
    fun severalFoodsAddedAtOnce_areAllAssumedForTheMealOfThatTime() = runEatingTest {
        val dish = recipe(grams(900.0), food("Rice", grams(300.0)))

        service.addFoods(listOf(pancakes, pasta, dish), stashId = null, addedAt = mondayAt17)

        assertEquals(listOf(pancakes, pasta, dish), assumed())
        assertEquals(setOf(dinner.id), portions().map { it.mealId }.toSet())
        assertEquals(emptyList(), portions(date = LocalDate(2026, 1, 6)))
    }

    @Test
    fun addedFood_isStoredTogetherWithItsUsePlan() = runEatingTest {
        eventStore.writes.clear()

        service.addFoods(listOf(pancakes), stashId = null, addedAt = mondayAt17)

        assertEquals(
            listOf(StashCreatedEvent::class, BatchAddedEvent::class, UsePlanCreatedEvent::class),
            eventStore.writes.single().map { it::class },
        )
    }

    @Test
    fun batchWithoutAUsePlan_isNotAssumed() = runEatingTest {
        stashService.addFoods(listOf(pasta), stashId = null, addedAt = mondayAt17)
        service.addFoods(listOf(pancakes), stashId = null, addedAt = mondayAt17)

        assertEquals(listOf(pancakes), assumed())
        val pancakesId = stashService.observeBatches().first().last().id
        assertEquals(setOf(pancakesId), service.observeAssumedBatches().first())
    }

    @Test
    fun logging2Of10PancakesTheNextDay_leaves8AssumedForMonday() = runEatingTest {
        service.addFoods(listOf(pancakes), stashId = null, addedAt = mondayAt17)

        log(pancakes.copy(quantity = servings(2.0)))

        assertEquals(listOf(pancakes.copy(quantity = servings(8.0))), assumed())
    }

    @Test
    fun loggingARecipeWith200gOf1000gPasta_leaves800gAssumed() = runEatingTest {
        service.addFoods(listOf(pasta), stashId = null, addedAt = mondayAt17)

        log(recipe(grams(300.0), pasta.copy(quantity = grams(200.0)), food("Oil", grams(100.0))))

        assertEquals(listOf(pasta.copy(quantity = grams(800.0))), assumed())
    }

    @Test
    fun batchMovedToAnotherStash_staysAssumedInTheSameMeal() = runEatingTest {
        val work = StashId()
        service.addFoods(listOf(pasta), stashId = null, addedAt = mondayAt17)
        val before = portions()
        stashService.handle(StashListCommand.Create(work, "Work"))

        stashService.moveBatch(before.single().batchId, work)

        assertEquals(work, stashService.observeBatches().first().single().stashId)
        assertEquals(before, portions())
    }

    @Test
    fun assumedFood_countsForTheFirstProfileOnly() = runEatingTest {
        service.addFoods(listOf(pasta), stashId = null, addedAt = mondayAt17)

        assertEquals(1, portions(first.id).size)
        assertEquals(emptyList(), portions(second.id))
    }

    private fun runEatingTest(block: suspend () -> Unit) = runTest {
        mealPlanService.handle(MealPlanCommand.Initialize(Language.English, listOf(lunch, dinner)))
        accountService.handle(AccountCommand.AddProfile(first))
        accountService.handle(AccountCommand.AddProfile(second))
        block()
    }

    private suspend fun portions(profileId: ProfileId = first.id, date: LocalDate = monday) =
        service.observePortions(profileId, date).first()

    private suspend fun assumed() = portions().map { it.food }

    private suspend fun log(food: MeasuredFoodSnapshot) =
        stashService.takeFood(
            FoodDiaryEntry(
                id = FoodDiaryEntryId(),
                profileIds = setOf(first.id),
                snapshot = food,
                timestamp = mondayAt17 + 1.days - 4.hours,
                mealId = lunch.id,
            )
        )

    private fun profile(name: String) =
        Profile(
            name = name,
            avatar = Profile.Avatar.Predefined(Profile.Avatar.Predefined.Variant.Man),
        )
}
