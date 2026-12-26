package com.maksimowiczm.foodyou.stash.application

import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.stash.domain.BatchAddedEvent
import com.maksimowiczm.foodyou.stash.domain.BatchEvent
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.domain.apply

class BatchProjection(private val repository: BatchRepository) : EventHandler<BatchEvent> {
    override suspend fun handle(event: BatchEvent) {
        when (event) {
            is BatchAddedEvent -> repository.save(checkNotNull(null.apply(event)))
        }
    }
}
