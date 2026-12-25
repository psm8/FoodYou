package com.maksimowiczm.foodyou.preferences.infrastructure

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.maksimowiczm.foodyou.account.domain.HomeCard
import com.maksimowiczm.foodyou.preferences.domain.HomeCardsOrderPreference

class HomeCardsOrderPreferenceProvider(dataStore: DataStore<Preferences>) :
    DataStoreProvider<HomeCardsOrderPreference>(dataStore) {
    override fun Preferences.map(): HomeCardsOrderPreference {
        val stored =
            this[dataStoreKey]?.split(",")?.mapNotNull { name ->
                HomeCard.entries.find { it.name == name }
            } ?: return HomeCardsOrderPreference(HomeCard.defaultOrder)

        // The order may have been stored by a version with other cards.
        return HomeCardsOrderPreference((stored + HomeCard.defaultOrder).distinct())
    }

    override fun MutablePreferences.apply(value: HomeCardsOrderPreference) {
        this[dataStoreKey] = value.homeCardsOrder.joinToString(",") { it.name }
    }

    override val key: String = HomeCardsOrderPreference::class.qualifiedName!!

    private companion object {
        private val dataStoreKey = stringPreferencesKey("device:homeCardsOrder")
    }
}
