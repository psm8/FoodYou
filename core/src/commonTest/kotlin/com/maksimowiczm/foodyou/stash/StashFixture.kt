package com.maksimowiczm.foodyou.stash

import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.common.event.subscribe
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.application.QuickFoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCompositionRepository
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryMealRepository
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryMealRepository
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.application.StashFoodDiarySynchronizer
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.application.createDiaryEntry
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import com.maksimowiczm.foodyou.stash.domain.StashSource
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

internal val monday = Instant.parse("2026-01-05T12:00:00Z")
internal val friday = Instant.parse("2026-01-09T12:00:00Z")

internal fun runStashTest(block: suspend StashFixture.() -> Unit) = runTest {
    StashFixture(this).block()
}

/** The diary and the stash, connected by their events. */
internal class StashFixture(val test: TestScope) {
    private val logged = mutableListOf<FoodDiaryEntryId>()

    val eventStore = FakeEventStore()
    private val notifier = InMemoryEventNotifier()
    private val batches = FakeBatchRepository()
    val stash = StashService(eventStore, notifier, batches)
    val diary =
        FoodDiaryService(
            eventStore,
            notifier,
            object : FoodDiaryEntryCompositionRepository {
                override suspend fun findEntriesUsing(id: FoodSnapshotId.Tracked) = logged

                override suspend fun saveReferences(
                    id: FoodDiaryEntryId,
                    trackedIds: Set<FoodSnapshotId.Tracked>,
                ) = Unit

                override suspend fun removeReferences(id: FoodDiaryEntryId) = Unit
            },
            object : FoodDiaryEntryMealRepository {
                override suspend fun findEntriesUsing(mealId: MealId) =
                    emptyList<FoodDiaryEntryId>()

                override suspend fun saveReference(
                    diaryEntryId: FoodDiaryEntryId,
                    mealId: MealId,
                ) = Unit

                override suspend fun removeReference(entryId: FoodDiaryEntryId) = Unit
            },
        )
    val quickDiary =
        QuickFoodDiaryService(
            eventStore,
            notifier,
            object : QuickFoodDiaryEntryMealRepository {
                override suspend fun findEntriesUsing(mealId: MealId) =
                    emptyList<QuickFoodDiaryEntryId>()

                override suspend fun saveReference(
                    diaryEntryId: QuickFoodDiaryEntryId,
                    mealId: MealId,
                ) = Unit

                override suspend fun removeReference(entryId: QuickFoodDiaryEntryId) = Unit
            },
        )
    val synchronizer = StashFoodDiarySynchronizer(stash, diary)
    val home = StashId()
    val work = StashId()

    init {
        val _ = notifier.subscribe(test.backgroundScope, synchronizer)
        test.runCurrent()
    }

    suspend fun add(
        food: MeasuredFoodSnapshot,
        addedAt: Instant = monday,
        stashId: StashId? = null,
    ) {
        test.runCurrent()
        if (stashId != null) {
            stash.handle(StashListCommand.Create(home, "Home"))
            stash.handle(StashListCommand.Create(work, "Work"))
        }
        stash.addFoods(listOf(food), stashId = stashId, addedAt = addedAt)
    }

    suspend fun changeSource(
        id: FoodDiaryEntryId,
        source: StashSource?,
        change: (FoodDiaryEntry) -> FoodDiaryEntry = { it },
    ) {
        test.runCurrent()
        val saved = checkNotNull(diary.observe(id).first())
        stash.changeSource(change(saved), saved, source)
    }

    suspend fun log(
        food: MeasuredFoodSnapshot,
        at: Instant = friday,
        profiles: Set<ProfileId> = setOf(profile),
        mealId: MealId = MealId(),
        source: StashSource? = null,
    ): FoodDiaryEntryId {
        val id = FoodDiaryEntryId()
        logged += id
        val command = FoodDiaryEntryCommand.Create(id, profiles, food, mealId, at)
        createDiaryEntry(command, source, diary, stash)
        return id
    }

    /** Saves the entry form. */
    suspend fun save(
        id: FoodDiaryEntryId,
        source: StashSource?,
        change: (FoodDiaryEntry) -> FoodDiaryEntry,
    ) {
        changeSource(id, source, change)
        edit(id, change)
    }

    suspend fun edit(id: FoodDiaryEntryId, change: (FoodDiaryEntry) -> FoodDiaryEntry?) =
        diary.handle(id, FoodDiaryEntryCommand.Update(change))

    suspend fun left(): List<FoodSnapshotQuantity> = batches().map { it.amountLeft }

    suspend fun batches(): List<Batch> {
        test.runCurrent()
        return stash.observeBatches().first()
    }
}
