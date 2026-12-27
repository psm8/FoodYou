package com.maksimowiczm.foodyou.photologging.infrastructure

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdate
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdateRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

internal class PhotoUpdateRepositoryImpl(private val dataStore: DataStore<Preferences>) :
    PhotoUpdateRepository {
    override fun observe(): Flow<List<PhotoUpdate>> = dataStore.data.map { it.photoUpdates() }

    override suspend fun update(transform: (List<PhotoUpdate>) -> List<PhotoUpdate>) {
        val _ = dataStore.edit { it[key] = Json.encodeToString(transform(it.photoUpdates())) }
    }

    private fun Preferences.photoUpdates(): List<PhotoUpdate> =
        this[key]?.let { Json.decodeFromString(it) } ?: emptyList()

    private companion object {
        val key = stringPreferencesKey("photoserver:updates")
    }
}
