package com.maksimowiczm.foodyou.features.diary

import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.StashSource
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Creates a diary entry that takes its food from [source], or automatically when it is null. */
internal suspend fun createDiaryEntry(
    command: FoodDiaryEntryCommand.Create,
    source: StashSource?,
    foodDiaryService: FoodDiaryService,
    stashService: StashService,
) {
    val entry =
        FoodDiaryEntry(
            id = command.id,
            profileIds = command.profileIds,
            snapshot = command.snapshot,
            timestamp = command.entryTimestamp,
            mealId = command.mealId,
        )
    // Leaving the screen must not store the source without the entry.
    withContext(NonCancellable) {
        stashService.chooseSource(entry, source)
        foodDiaryService.handle(entry.id, command)
    }
}
