package io.github.psm8.kcalibi.shopreceipts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.extension.set
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class BiedronkaConnectionRepository(private val dataStore: DataStore<Preferences>) {
    /** Null when the user has not logged in. */
    fun observe(): Flow<BiedronkaConnection?> =
        dataStore.data.map { preferences ->
            BiedronkaConnection(
                accessToken = SoftwareEncrypted(preferences[accessToken] ?: return@map null),
                refreshToken = SoftwareEncrypted(preferences[refreshToken] ?: return@map null),
                connectedAt =
                    Instant.fromEpochMilliseconds(preferences[connectedAt] ?: return@map null),
                refreshedAt = preferences[refreshedAt]?.let(Instant::fromEpochMilliseconds),
            )
        }

    suspend fun save(connection: BiedronkaConnection) {
        dataStore.edit {
            it[accessToken] = connection.accessToken.data
            it[refreshToken] = connection.refreshToken.data
            it[connectedAt] = connection.connectedAt.toEpochMilliseconds()
            it[refreshedAt] = connection.refreshedAt?.toEpochMilliseconds()
        }
    }

    private companion object {
        val accessToken = byteArrayPreferencesKey("biedronka:accessToken")
        val refreshToken = byteArrayPreferencesKey("biedronka:refreshToken")
        val connectedAt = longPreferencesKey("biedronka:connectedAt")
        val refreshedAt = longPreferencesKey("biedronka:refreshedAt")
    }
}
