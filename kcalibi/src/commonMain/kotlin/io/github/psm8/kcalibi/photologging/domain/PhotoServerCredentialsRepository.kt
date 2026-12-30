package io.github.psm8.kcalibi.photologging.domain

import kotlinx.coroutines.flow.Flow

interface PhotoServerCredentialsRepository {
    /** Null when photo logging is not set up. */
    fun observe(): Flow<PhotoServerCredentials?>

    suspend fun save(credentials: PhotoServerCredentials?)
}
