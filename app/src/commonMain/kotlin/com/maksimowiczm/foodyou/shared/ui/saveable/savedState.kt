package com.maksimowiczm.foodyou.shared.ui.saveable

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.json.Json

/** State that survives the system closing the app in the background, stored under [key]. */
internal inline fun <reified T> ViewModel.savedState(
    handle: SavedStateHandle,
    key: String,
    initial: T,
): MutableStateFlow<T> {
    val saved = handle.get<String>(key)?.let { Json.decodeFromString<T>(it) }
    val state = MutableStateFlow(saved ?: initial)
    state.onEach { handle[key] = Json.encodeToString(it) }.launchIn(viewModelScope)
    return state
}
