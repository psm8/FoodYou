package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.stash.domain.StashSource

/** @property source where the entry takes its food from, or automatically when it is null. */
data class NewDiaryEntry(val command: FoodDiaryEntryCommand.Create, val source: StashSource?)

/** Creates a diary entry that takes its food from [source], or automatically when it is null. */
suspend fun createDiaryEntry(
    command: FoodDiaryEntryCommand.Create,
    source: StashSource?,
    foodDiaryService: FoodDiaryService,
    stashService: StashService,
) =
    createDiaryEntries(
        listOf(NewDiaryEntry(command, source)),
        foodDiaryService,
        stashService,
    )

/** Creates all [entries] or none. They take their food from the stashes in this order. */
suspend fun createDiaryEntries(
    entries: List<NewDiaryEntry>,
    foodDiaryService: FoodDiaryService,
    stashService: StashService,
) =
    stashService.chooseSources(
        entries = entries,
        creation = entries.map { foodDiaryService.creationOf(it.command) },
    )
