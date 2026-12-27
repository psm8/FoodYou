package com.maksimowiczm.foodyou.photologging.infrastructure

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.edit
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.extension.set
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentials
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentialsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class PhotoServerCredentialsRepositoryImpl(private val dataStore: DataStore<Preferences>) :
    PhotoServerCredentialsRepository {
    override fun observe(): Flow<PhotoServerCredentials?> =
        dataStore.data.map { preferences ->
            val address = preferences[address]
            val key = preferences[key]
            if (address != null && key != null)
                PhotoServerCredentials(SoftwareEncrypted(address), SoftwareEncrypted(key))
            else null
        }

    override suspend fun save(credentials: PhotoServerCredentials?) {
        dataStore.edit {
            it[address] = credentials?.address?.data
            it[key] = credentials?.key?.data
        }
    }

    private companion object {
        val address = byteArrayPreferencesKey("photoserver:address")
        val key = byteArrayPreferencesKey("photoserver:key")
    }
}
