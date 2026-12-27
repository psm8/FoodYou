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
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class StashUiState(
    val stash: Stash,
    val batches: List<Batch>,
    val assumedBatches: Set<BatchId>,
)

class StashListViewModel(
    private val stashService: StashService,
    assumedEatingService: AssumedEatingService,
) : ViewModel() {
    val stashes =
        combine(
                stashService.observeStashes(),
                stashService.observeBatches(),
                assumedEatingService.observeAssumedBatches(),
            ) { stashes, batches, assumedBatches ->
                val batchesByStash = batches.groupBy { it.stashId }
                stashes.map { stash ->
                    val stashBatches = batchesByStash[stash.id].orEmpty()
                    StashUiState(
                        stash = stash,
                        batches = stashBatches,
                        assumedBatches =
                            assumedBatches intersect stashBatches.map { it.id }.toSet(),
                    )
                }
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue = null,
            )

    fun create(name: String) = handle(StashListCommand.Create(id = StashId(), name = name))

    fun rename(id: StashId, name: String) = handle(StashListCommand.Rename(id, name))

    fun changePriority(id: StashId, by: Int) = handle(StashListCommand.ChangePriority(id, by))

    fun delete(id: StashId) = handle(StashListCommand.Delete(id))

    fun moveBatch(id: BatchId, stashId: StashId) {
        viewModelScope.launch { stashService.moveBatch(id, stashId) }
    }

    private fun handle(command: StashListCommand) {
        viewModelScope.launch { stashService.handle(command) }
    }
}
