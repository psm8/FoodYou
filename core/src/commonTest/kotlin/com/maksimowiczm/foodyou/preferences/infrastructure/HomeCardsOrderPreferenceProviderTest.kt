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
    fun observe_storedByVersionWithOtherCards_keepsOrderAndAddsMissingCardLast() = runTest {
        val stored = preferencesOf(storedKey to "MealCards,Goals,Calendar,MealCards")

        assertEquals(
            listOf(HomeCard.MealCards, HomeCard.Calendar, HomeCard.Stash),
            HomeCardsOrderPreferenceProvider(FakeDataStore(stored))
                .observe()
                .first()
                .homeCardsOrder,
        )
    }

    @Test
    fun update_cardMoved_isStored() = runTest {
        val provider = HomeCardsOrderPreferenceProvider(FakeDataStore(preferencesOf()))

        provider.update { it.move(HomeCard.MealCards, -2) }

        assertEquals(
            listOf(HomeCard.MealCards, HomeCard.Calendar, HomeCard.Stash),
            provider.observe().first().homeCardsOrder,
        )
    }

    @Test
    fun update_firstCardMovedUp_staysFirst() = runTest {
        val provider = HomeCardsOrderPreferenceProvider(FakeDataStore(preferencesOf()))

        provider.update { it.move(HomeCard.Calendar, -1) }

        assertEquals(HomeCard.defaultOrder, provider.observe().first().homeCardsOrder)
    }

    private class FakeDataStore(initial: Preferences) : DataStore<Preferences> {
        override val data = MutableStateFlow(initial)

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences
        ): Preferences = transform(data.value).also { data.value = it }
    }
}
