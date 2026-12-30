package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntry
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.stash.domain.EntryStashes
import com.maksimowiczm.foodyou.stash.domain.StashSource
import com.maksimowiczm.foodyou.stash.domain.afterSaving
import kotlinx.datetime.TimeZone

/** @property source where the entry takes its food from, or automatically when it is null. */
data class NewDiaryEntry(val command: FoodDiaryEntryCommand.Create, val source: StashSource?)

/** Creates a diary entry that takes its food from [source], or automatically when it is null. */
suspend fun createDiaryEntry(
    command: FoodDiaryEntryCommand.Create,
    source: StashSource?,
    foodDiaryService: FoodDiaryService,
    stashService: StashService,
) = stashService.createDiaryEntry(NewDiaryEntry(command, source), foodDiaryService::creationOf)

/** The stashes once the new [entries] took their food, each after the ones before it. */
fun EntryStashes.afterSaving(entries: List<NewDiaryEntry>, timeZone: TimeZone): EntryStashes =
    entries.fold(this) { left, new -> left.afterSaving(new.toEntry(), new.source, timeZone) }

internal fun NewDiaryEntry.toEntry() =
    FoodDiaryEntry(
        id = command.id,
        profileIds = command.profileIds,
        snapshot = command.snapshot,
        timestamp = command.entryTimestamp,
        mealId = command.mealId,
    )
