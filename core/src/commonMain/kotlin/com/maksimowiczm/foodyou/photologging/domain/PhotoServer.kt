package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.Result

/** Reads the food and the weight from scale photos, and keeps the confirmed ones. */
interface PhotoServer {
    /** Asks the server whether the key is right. */
    suspend fun checkKey(
        credentials: PhotoServerCredentials.Decrypted
    ): Result<Unit, PhotoServerError>

    /**
     * @param photo a JPEG file.
     * @param foods what the photo can show, most likely first.
     */
    suspend fun recognise(
        credentials: PhotoServerCredentials.Decrypted,
        photo: ByteArray,
        foods: List<ListedFood>,
    ): Result<Recognition, PhotoServerError>

    /** Confirms or deletes photos. Sending the same [update] again does no harm. */
    suspend fun send(
        credentials: PhotoServerCredentials.Decrypted,
        update: PhotoUpdate,
    ): Result<Unit, PhotoServerError>
}

enum class PhotoServerError {
    NotSetUp,
    WrongKey,
    DailyLimitReached,
    NoConnection,
    ServerFailed,

    /** The server would never accept the same request, for example because the photo is gone. */
    Refused,
}
