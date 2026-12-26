package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryAnonymizedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCreatedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryDeletedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryImportedFoodYou3Event
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryMealLinkedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryMealUnlinkedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryProfileIdsChangedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntrySnapshotChangedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryTimestampChangedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.apply
import com.maksimowiczm.foodyou.stash.domain.isSameMeal
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone

/**
 * Takes eaten food from the stashes.
 *
 * Works with the stored entry, not with the change in the event: quick edits can be announced in a
 * different order than they were stored.
 */
class StashFoodDiarySynchronizer(
    private val stashService: StashService,
    private val foodDiaryService: FoodDiaryService,
) : EventHandler<FoodDiaryEntryEvent> {
    override suspend fun handle(event: FoodDiaryEntryEvent) {
        when (event) {
            is FoodDiaryEntryCreatedEntryEvent ->
                storedEntry(event.diaryEntryId)?.let { stashService.takeFood(it) }

            is FoodDiaryEntryProfileIdsChangedEntryEvent -> followEdit(event.diaryEntryId, event)

            is FoodDiaryEntrySnapshotChangedEntryEvent -> followEdit(event.diaryEntryId, event)

            is FoodDiaryEntryTimestampChangedEntryEvent -> followEdit(event.diaryEntryId, event)

            is FoodDiaryEntryDeletedEntryEvent -> stashService.returnFood(event.diaryEntryId)

            // Food from an imported diary was never in a stash.
            is FoodDiaryEntryImportedFoodYou3Event -> Unit

            is FoodDiaryEntryMealLinkedEntryEvent -> Unit

            is FoodDiaryEntryMealUnlinkedEntryEvent -> Unit

            is FoodDiaryEntryAnonymizedEntryEvent -> Unit
        }
    }

    private suspend fun followEdit(id: FoodDiaryEntryId, event: FoodDiaryEntryEvent) {
        val stored = storedEntry(id) ?: return
        val before = foodDiaryService.loadBefore(id, event)
        val after = before.apply(event)

        // The batches follow a changed food themselves. The entry can be halfway: a new package
        // size reaches an ingredient before it reaches the recipe.
        val isSameMeal =
            before != null &&
                after != null &&
                isSameMeal(before, after, TimeZone.currentSystemDefault())
        if (isSameMeal) stashService.keepTakenFood(stored) else stashService.adjustTakenFood(stored)
    }

    /** Null when the entry has been deleted since. */
    private suspend fun storedEntry(id: FoodDiaryEntryId): FoodDiaryEntry? =
        foodDiaryService.observe(id).first()
}
