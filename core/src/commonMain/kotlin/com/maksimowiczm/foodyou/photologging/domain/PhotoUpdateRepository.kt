package com.maksimowiczm.foodyou.photologging.domain

import kotlinx.coroutines.flow.Flow

/** The updates the photo server has not received yet, oldest first. */
interface PhotoUpdateRepository {
    fun observe(): Flow<List<PhotoUpdate>>

    suspend fun update(transform: (List<PhotoUpdate>) -> List<PhotoUpdate>)
}
