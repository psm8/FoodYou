package io.github.psm8.kcalibi.shopreceipts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** For all shops, and kept when one is disconnected. */
internal class ReceiptSettingsRepository(private val dataStore: DataStore<Preferences>) {
    fun observeAskBeforeAdding(): Flow<Boolean> =
        dataStore.data.map { it[askBeforeAdding] ?: false }.distinctUntilChanged()

    suspend fun setAskBeforeAdding(isOn: Boolean) {
        val _ = dataStore.edit { it[askBeforeAdding] = isOn }
    }

    private companion object {
        val askBeforeAdding = booleanPreferencesKey("receipts:askBeforeAdding")
    }
}
