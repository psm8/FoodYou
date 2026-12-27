package com.maksimowiczm.foodyou.photologging.domain

import kotlinx.coroutines.flow.Flow

interface PhotoServerCredentialsRepository {
    /** Null when photo logging is not set up. */
    fun observe(): Flow<PhotoServerCredentials?>

    suspend fun save(credentials: PhotoServerCredentials?)
}
