package com.maksimowiczm.foodyou.stash.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class StashListTest {
    private val home = Stash(id = StashId(), name = "Home")

    @Test
    fun create_secondStash_getsLowestPriority() {
        val stashes = StashList(listOf(home))
        val workId = StashId()

        val events = stashes.decide(StashListCommand.Create(workId, "Work"))

        assertEquals(listOf<StashListEvent>(StashCreatedEvent(workId, "Work")), events)
        assertEquals(
            listOf(home, Stash(workId, "Work")),
            events.fold(stashes) { state, event -> state.apply(event) }.stashes,
        )
    }

    @Test
    fun create_sameStashTwice_producesNoEvents() {
        val events = StashList(listOf(home)).decide(StashListCommand.Create(home.id, home.name))

        assertEquals(emptyList(), events)
    }

    @Test
    fun create_blankName_fails() {
        assertFailsWith<IllegalArgumentException> {
            StashList().decide(StashListCommand.Create(StashId(), " "))
        }
    }
}
