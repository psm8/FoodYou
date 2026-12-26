package com.maksimowiczm.foodyou.features.stash

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable data class StashUiState(val stash: Stash, val batches: List<Batch>)

class StashListViewModel(private val stashService: StashService) : ViewModel() {
    val stashes =
        combine(stashService.observeStashes(), stashService.observeBatches()) { stashes, batches ->
                val batchesByStash = batches.groupBy { it.stashId }
                stashes.map { StashUiState(it, batchesByStash[it.id].orEmpty()) }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue = null,
            )

    fun create(name: String) = change {
        handle(StashListCommand.Create(id = StashId(), name = name))
    }

    fun rename(id: StashId, name: String) = change { handle(StashListCommand.Rename(id, name)) }

    /** Moves the stash [by] places, up when negative. */
    fun changePriority(id: StashId, by: Int) = change {
        handle(StashListCommand.ChangePriority(id, by))
    }

    fun delete(id: StashId) = change { handle(StashListCommand.Delete(id)) }

    fun moveBatch(id: BatchId, stashId: StashId) = change { moveBatch(id, stashId) }

    /** The user has confirmed the [change] already, so leaving the screen must not drop it. */
    private fun change(change: suspend StashService.() -> Unit) {
        viewModelScope.launch { withContext(NonCancellable) { stashService.change() } }
    }
}
