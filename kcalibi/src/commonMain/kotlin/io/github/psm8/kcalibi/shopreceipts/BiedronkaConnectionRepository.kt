package io.github.psm8.kcalibi.shopreceipts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.byteArrayPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.extension.set
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class BiedronkaConnectionRepository(private val dataStore: DataStore<Preferences>) {
    /** Null when the user has not logged in. */
    fun observe(): Flow<BiedronkaConnection?> =
        dataStore.data.map { it.connection() }.distinctUntilChanged()

    /** Nothing else changes the connection between reading and storing it. */
    internal suspend fun update(transform: (BiedronkaConnection?) -> BiedronkaConnection?) {
        val _ = dataStore.edit { it.store(transform(it.connection())) }
    }

    private fun Preferences.connection(): BiedronkaConnection? {
        return BiedronkaConnection(
            BiedronkaConnection.EncryptedTokens(
                access = SoftwareEncrypted(this[accessToken] ?: return null),
                refresh = SoftwareEncrypted(this[refreshToken] ?: return null),
            ),
            connectedAt = this[connectedAt]?.let(Instant::fromEpochMilliseconds),
            checkedAt = this[checkedAt]?.let(Instant::fromEpochMilliseconds),
            problem = this[problem]?.let { name -> ShopProblem.entries.find { it.name == name } },
            missing = this[missing].orEmpty(),
        )
    }

    private fun MutablePreferences.store(connection: BiedronkaConnection?) {
        this[accessToken] = connection?.tokens?.access?.data
        this[refreshToken] = connection?.tokens?.refresh?.data
        this[connectedAt] = connection?.connectedAt?.toEpochMilliseconds()
        this[checkedAt] = connection?.checkedAt?.toEpochMilliseconds()
        this[problem] = connection?.problem?.name
        this[missing] = connection?.missing
    }

    private companion object {
        val accessToken = byteArrayPreferencesKey("biedronka:accessToken")
        val refreshToken = byteArrayPreferencesKey("biedronka:refreshToken")
        val connectedAt = longPreferencesKey("biedronka:connectedAt")
        val checkedAt = longPreferencesKey("biedronka:checkedAt")
        val problem = stringPreferencesKey("biedronka:problem")
        val missing = stringSetPreferencesKey("biedronka:missing")
    }
}
