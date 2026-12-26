package com.maksimowiczm.foodyou.stash.domain

import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlin.test.Test
import kotlin.test.assertEquals

class StashSourceTest {
    private val entryId = FoodDiaryEntryId()
    private val work = StashSource.FromStash(StashId())
    private val atHome = BatchId()
    private val chosen = ChosenSource(work, released = setOf(atHome))

    @Test
    fun choose_sameChoiceAgain_producesNoEvents() {
        val command = StashSourceCommand.Choose(entryId, work, setOf(atHome))

        assertEquals(emptyList(), chosen.decide(command))
    }

    @Test
    fun choose_sameSourceWithOtherReleasedBatches_producesAnEvent() {
        val released = setOf(atHome, BatchId())

        val events = chosen.decide(StashSourceCommand.Choose(entryId, work, released))

        assertEquals(
            listOf<StashSourceEvent>(StashSourceChosenEvent(entryId, work, released)),
            events,
        )
        assertEquals(ChosenSource(work, released), events.toChosenSource())
    }
}
