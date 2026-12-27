package com.maksimowiczm.foodyou.fooddiary.application

import com.maksimowiczm.foodyou.common.di.applicationCoroutineScope
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.inMemoryEventBus
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCompositionRepository
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryMealRepository
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryMealRepository
import com.maksimowiczm.foodyou.fooddiary.foodDiary
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlanCommand
import com.maksimowiczm.foodyou.mealplan.mealPlan
import com.maksimowiczm.foodyou.stash.FakeEventStore
import com.maksimowiczm.foodyou.stash.cheese
import com.maksimowiczm.foodyou.stash.monday
import com.maksimowiczm.foodyou.stash.profile
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/** A meal deleted while the link between it and a new entry is still being written. */
class DeletedMealLinkTest {
    private val breakfast = Meal(MealId(), "Breakfast", Meal.TimeWindow.AllDay)
    private val lunch = Meal(MealId(), "Lunch", Meal.TimeWindow.AllDay)

    @Test
    fun `when its meal is deleted before the link is written, the entry ends up without a meal`() =
        runDiaryTest {
            val diary = get<FoodDiaryService>()
            val id = FoodDiaryEntryId()
            diary.handle(
                id,
                FoodDiaryEntryCommand.Create(
                    id = id,
                    profileIds = setOf(profile),
                    snapshot = cheese(100.0),
                    mealId = breakfast.id,
                    entryTimestamp = monday,
                ),
            )

            deleteBreakfast()

            assertNull(checkNotNull(diary.observe(id).first()).mealId)
        }

    @Test
    fun `when its meal is deleted before the link is written, the quick entry ends up without a meal`() =
        runDiaryTest {
            val diary = get<QuickFoodDiaryService>()
            val id = QuickFoodDiaryEntryId()
            diary.handle(
                id,
                QuickFoodDiaryEntryCommand.Create(
                    id = id,
                    profileIds = setOf(profile),
                    name = "Coffee",
                    nutritionFacts = NutritionFacts(),
                    mealId = breakfast.id,
                    entryTimestamp = monday,
                ),
            )

            deleteBreakfast()

            assertNull(checkNotNull(diary.observe(id).first()).mealId)
        }

    /** Runs with the real event handlers of the diary, on virtual time. */
    private fun runDiaryTest(block: suspend Koin.() -> Unit) = runTest {
        val application = koinApplication {
            modules(
                module {
                    applicationCoroutineScope { backgroundScope }
                    inMemoryEventBus()
                    foodDiary()
                    mealPlan()
                },
                module {
                    single<EventStore> { FakeEventStore() }
                    single<FoodDiaryEntryCompositionRepository> { NoCompositions() }
                    single<FoodDiaryEntryMealRepository> { SlowMealLinks() }
                    single<QuickFoodDiaryEntryMealRepository> { SlowQuickMealLinks() }
                },
            )
        }
        try {
            runCurrent()
            application.koin
                .get<MealPlanService>()
                .handle(MealPlanCommand.UpdateMeals(listOf(breakfast, lunch)))
            application.koin.block()
        } finally {
            application.close()
        }
    }

    private suspend fun Koin.deleteBreakfast() {
        get<MealPlanService>().handle(MealPlanCommand.UpdateMeals(listOf(lunch)))
        delay(1.minutes)
    }

    private class SlowMealLinks : FoodDiaryEntryMealRepository {
        private val links = mutableMapOf<FoodDiaryEntryId, MealId>()

        override suspend fun findEntriesUsing(mealId: MealId) =
            links.filterValues { it == mealId }.keys.toList()

        override suspend fun saveReference(diaryEntryId: FoodDiaryEntryId, mealId: MealId) {
            delay(1.seconds)
            links[diaryEntryId] = mealId
        }

        override suspend fun removeReference(entryId: FoodDiaryEntryId) {
            links -= entryId
        }
    }

    private class SlowQuickMealLinks : QuickFoodDiaryEntryMealRepository {
        private val links = mutableMapOf<QuickFoodDiaryEntryId, MealId>()

        override suspend fun findEntriesUsing(mealId: MealId) =
            links.filterValues { it == mealId }.keys.toList()

        override suspend fun saveReference(diaryEntryId: QuickFoodDiaryEntryId, mealId: MealId) {
            delay(1.seconds)
            links[diaryEntryId] = mealId
        }

        override suspend fun removeReference(entryId: QuickFoodDiaryEntryId) {
            links -= entryId
        }
    }

    private class NoCompositions : FoodDiaryEntryCompositionRepository {
        override suspend fun findEntriesUsing(id: FoodSnapshotId.Tracked) =
            emptyList<FoodDiaryEntryId>()

        override suspend fun saveReferences(
            id: FoodDiaryEntryId,
            trackedIds: Set<FoodSnapshotId.Tracked>,
        ) = Unit

        override suspend fun removeReferences(id: FoodDiaryEntryId) = Unit
    }
}
