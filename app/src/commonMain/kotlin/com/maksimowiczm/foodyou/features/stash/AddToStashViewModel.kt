package com.maksimowiczm.foodyou.features.stash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.StashId
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.NewFood
import io.github.psm8.kcalibi.assumedeating.Purchase
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AddToStashViewModel(
    stashService: StashService,
    private val assumedEatingService: AssumedEatingService,
) : ViewModel() {
    val stashes =
        stashService
            .observeStashes()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue = null,
            )

    private val eventChannel = Channel<Unit>()
    val addedUiEvent = eventChannel.receiveAsFlow()

    /** Adds the food once, also when it is confirmed again with the same [id]. */
    fun add(purchase: Purchase, stashId: StashId?, id: BatchId) {
        viewModelScope.launch {
            assumedEatingService.addFoods(
                foods = listOf(NewFood(id, purchase, stashId)),
                addedAt = Clock.System.now(),
            )
            eventChannel.send(Unit)
        }
    }
}
