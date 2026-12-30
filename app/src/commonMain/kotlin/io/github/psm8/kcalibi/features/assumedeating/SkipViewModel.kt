package io.github.psm8.kcalibi.features.assumedeating

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.AssumedPortion
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

class SkipViewModel(private val assumedEatingService: AssumedEatingService) : ViewModel() {
    private val eventChannel = Channel<List<AssumedPortion>>()

    /** The portions of each skip once it is stored, so that it can be undone. */
    val skippedUiEvent = eventChannel.receiveAsFlow()

    fun skip(portions: List<AssumedPortion>) {
        viewModelScope.launch {
            assumedEatingService.skip(portions)
            eventChannel.send(portions)
        }
    }

    fun undoSkip(portions: List<AssumedPortion>) {
        viewModelScope.launch { assumedEatingService.undoSkip(portions) }
    }
}
