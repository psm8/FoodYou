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

    private val work = Stash(id = StashId(), name = "Work")
    private val car = Stash(id = StashId(), name = "Car")

    @Test
    fun rename_keepsThePlaceInTheOrder() {
        val renamed = StashList(listOf(home, work)).handle(StashListCommand.Rename(home.id, "Flat"))

        assertEquals(listOf(home.copy(name = "Flat"), work), renamed.stashes)
    }

    @Test
    fun rename_blankName_fails() {
        assertFailsWith<IllegalArgumentException> {
            StashList(listOf(home)).decide(StashListCommand.Rename(home.id, " "))
        }
    }

    @Test
    fun rename_sameNameOrDeletedStash_producesNoEvents() {
        val stashes = StashList(listOf(home))

        assertEquals(emptyList(), stashes.decide(StashListCommand.Rename(home.id, "Home")))
        assertEquals(emptyList(), stashes.decide(StashListCommand.Rename(work.id, "Office")))
    }

    @Test
    fun changePriority_ofTheLastStash_movesItOnePlaceAtATime() {
        val once = StashList(listOf(home, work, car)).handle(changePriority(car, by = -1))

        assertEquals(listOf(home, car, work), once.stashes)
        assertEquals(listOf(car, home, work), once.handle(changePriority(car, by = -1)).stashes)
        assertEquals(listOf(home, work, car), once.handle(changePriority(car, by = 1)).stashes)
    }

    @Test
    fun changePriority_beyondTheEndsOrOfADeletedStash_producesNoEvents() {
        val stashes = StashList(listOf(home, work))

        assertEquals(emptyList(), stashes.decide(changePriority(home, by = -1)))
        assertEquals(emptyList(), stashes.decide(changePriority(work, by = 1)))
        assertEquals(emptyList(), stashes.decide(changePriority(car, by = 1)))
    }

    @Test
    fun delete_twice_removesOnlyThatStash() {
        val stashes = StashList(listOf(home, work)).handle(StashListCommand.Delete(home.id))

        assertEquals(listOf(work), stashes.stashes)
        assertEquals(emptyList(), stashes.decide(StashListCommand.Delete(home.id)))
    }

    private fun changePriority(stash: Stash, by: Int) =
        StashListCommand.ChangePriority(stash.id, by)

    private fun StashList.handle(command: StashListCommand) =
        decide(command).fold(this) { state, event -> state.apply(event) }
}
