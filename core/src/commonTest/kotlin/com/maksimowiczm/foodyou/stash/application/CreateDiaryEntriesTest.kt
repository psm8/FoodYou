package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.StashFixture
import com.maksimowiczm.foodyou.stash.bread
import com.maksimowiczm.foodyou.stash.cheese
import com.maksimowiczm.foodyou.stash.domain.StashSource
import com.maksimowiczm.foodyou.stash.domain.StashSourceEvent
import com.maksimowiczm.foodyou.stash.domain.toChosenSource
import com.maksimowiczm.foodyou.stash.friday
import com.maksimowiczm.foodyou.stash.profile
import com.maksimowiczm.foodyou.stash.runStashTest
import com.maksimowiczm.foodyou.stash.weight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first

class CreateDiaryEntriesTest {
    @Test
    fun createDiaryEntries_lastOneRejected_storesNothing() = runStashTest {
        add(bread(500.0))
        val accepted = entry(bread(100.0), StashSource.NotFromStash)
        val rejected = entry(cheese(100.0), profiles = emptySet())

        assertFailsWith<IllegalArgumentException> {
            createDiaryEntries(listOf(accepted, rejected), diary, stash)
        }

        assertNull(diary.observe(accepted.command.id).first())
        assertNull(chosenSource(accepted))
        assertEquals(listOf(weight(500.0)), left())
    }

    @Test
    fun createDiaryEntries_firstUsesUpHome_secondIsNotTakenFromHome() = runStashTest {
        add(bread(100.0), stashId = home)
        add(bread(500.0), stashId = work)
        val first = entry(bread(100.0))
        val second = entry(bread(100.0), StashSource.FromStash(home))
        val third = entry(bread(100.0))

        createDiaryEntries(listOf(first, second, third), diary, stash)

        assertEquals(StashSource.NotFromStash, chosenSource(second))
        assertEquals(listOf(weight(400.0)), left())
    }

    private suspend fun StashFixture.chosenSource(entry: NewDiaryEntry): StashSource? =
        eventStore
            .load("StashSource-${entry.command.id.id}")
            .filterIsInstance<StashSourceEvent>()
            .toChosenSource()
            ?.source

    private fun entry(
        food: MeasuredFoodSnapshot,
        source: StashSource? = null,
        profiles: Set<ProfileId> = setOf(profile),
    ) =
        NewDiaryEntry(
            FoodDiaryEntryCommand.Create(FoodDiaryEntryId(), profiles, food, MealId(), friday),
            source,
        )
}
