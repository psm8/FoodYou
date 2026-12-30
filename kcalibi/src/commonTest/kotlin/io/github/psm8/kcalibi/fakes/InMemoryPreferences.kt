package io.github.psm8.kcalibi.fakes

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.updateAndGet

internal class InMemoryPreferences : DataStore<Preferences> {
    override val data = MutableStateFlow(emptyPreferences())

    /** Makes writes fail before anything is stored. */
    var isWriteFailing = false

    override suspend fun updateData(
        transform: suspend (t: Preferences) -> Preferences
    ): Preferences {
        check(!isWriteFailing) { "The disk is full" }
        return data.updateAndGet { transform(it) }
    }
}
