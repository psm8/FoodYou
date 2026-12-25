package com.maksimowiczm.foodyou.features.stash

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.Stash
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

    fun create(name: String) {
        viewModelScope.launch {
            stashService.handle(StashListCommand.Create(id = StashId(), name = name))
        }
    }
}
