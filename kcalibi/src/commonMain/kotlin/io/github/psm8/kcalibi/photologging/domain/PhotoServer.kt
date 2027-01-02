package io.github.psm8.kcalibi.photologging.domain

import com.maksimowiczm.foodyou.common.Result
import io.github.psm8.kcalibi.receiptmatching.NameSuggestion
import io.github.psm8.kcalibi.receiptmatching.SentLine

/**
 * Reads the food and the weight from scale photos, and keeps the confirmed ones. Also suggests what
 * receipt lines are, and remembers what the user said they are.
 */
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

    /**
     * Returns one suggestion for each of the [lines], in their order.
     *
     * @param lines at most 50, because the server takes no more.
     * @param foods what the lines can be, at most 1000 and each once.
     */
    suspend fun suggest(
        credentials: PhotoServerCredentials.Decrypted,
        lines: List<SentLine>,
        foods: List<ListedFood>,
    ): Result<List<NameSuggestion>, PhotoServerError>

    /** Sending the same [update] again does no harm. */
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
