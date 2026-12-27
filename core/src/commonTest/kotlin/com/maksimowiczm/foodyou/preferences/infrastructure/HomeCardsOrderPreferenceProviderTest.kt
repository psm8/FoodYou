package com.maksimowiczm.foodyou.preferences.infrastructure

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.maksimowiczm.foodyou.account.domain.HomeCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

class HomeCardsOrderPreferenceProviderTest {
    private val storedKey = stringPreferencesKey("device:homeCardsOrder")

    @Test
    fun observe_storedByVersionWithOtherCards_keepsOrderAndAddsMissingCardsLast() = runTest {
        mapOf(
                // The default order before there was a goal card: still an order the user chose.
                "Calendar,Stash,MealCards" to
                    listOf(
                        HomeCard.Calendar,
                        HomeCard.Stash,
                        HomeCard.MealCards,
                        HomeCard.Goal,
                        HomeCard.LeftoverCheck,
                        HomeCard.CurrentMeal,
                    ),
                // Stored when there was a goal card, but no check button or current meal.
                "MealCards,Goal,Stash,Calendar" to
                    listOf(
                        HomeCard.MealCards,
                        HomeCard.Goal,
                        HomeCard.Stash,
                        HomeCard.Calendar,
                        HomeCard.LeftoverCheck,
                        HomeCard.CurrentMeal,
                    ),
                // An unknown card, one stored twice and four missing ones.
                "MealCards,Goals,Calendar,MealCards" to
                    listOf(
                        HomeCard.MealCards,
                        HomeCard.Calendar,
                        HomeCard.Goal,
                        HomeCard.LeftoverCheck,
                        HomeCard.CurrentMeal,
                        HomeCard.Stash,
                    ),
            )
            .forEach { (stored, expected) ->
                assertEquals(expected, observeOrder(preferencesOf(storedKey to stored)), stored)
            }
    }

    @Test
    fun update_cardMoved_isStored() = runTest {
        val provider = HomeCardsOrderPreferenceProvider(FakeDataStore(preferencesOf()))

        provider.update { it.move(HomeCard.MealCards, -2) }

        assertEquals(
            listOf(
                HomeCard.Goal,
                HomeCard.LeftoverCheck,
                HomeCard.CurrentMeal,
                HomeCard.MealCards,
                HomeCard.Stash,
                HomeCard.Calendar,
            ),
            provider.observe().first().homeCardsOrder,
        )
    }

    @Test
    fun update_firstCardMovedUp_staysFirst() = runTest {
        val provider = HomeCardsOrderPreferenceProvider(FakeDataStore(preferencesOf()))

        provider.update { it.move(HomeCard.Goal, -1) }

        assertEquals(HomeCard.defaultOrder, provider.observe().first().homeCardsOrder)
    }

    private suspend fun observeOrder(stored: Preferences) =
        HomeCardsOrderPreferenceProvider(FakeDataStore(stored)).observe().first().homeCardsOrder

    private class FakeDataStore(initial: Preferences) : DataStore<Preferences> {
        override val data = MutableStateFlow(initial)

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences
        ): Preferences = transform(data.value).also { data.value = it }
    }
}
