package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.stash.domain.BatchAddedEvent
import com.maksimowiczm.foodyou.stash.domain.BatchEvent
import com.maksimowiczm.foodyou.stash.domain.BatchRepository

class BatchProjection(private val repository: BatchRepository) : EventHandler<BatchEvent> {
    override suspend fun handle(event: BatchEvent) {
        when (event) {
            is BatchAddedEvent ->
                repository.save(
                    Batch(
                        id = event.batchId,
                        stashId = event.stashId,
                        snapshot = event.snapshot,
                        addedAt = event.addedAt,
                    )
                )
        }
    }
}
