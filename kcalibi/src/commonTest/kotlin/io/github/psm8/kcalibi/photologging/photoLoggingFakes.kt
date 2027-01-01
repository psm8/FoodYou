package io.github.psm8.kcalibi.photologging

import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.domain.crypto.encryptString
import io.github.psm8.kcalibi.fakes.ReversingCrypto
import io.github.psm8.kcalibi.photologging.domain.ListedFood
import io.github.psm8.kcalibi.photologging.domain.NameSuggestion
import io.github.psm8.kcalibi.photologging.domain.PhotoServer
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentials
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentialsRepository
import io.github.psm8.kcalibi.photologging.domain.PhotoServerError
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdate
import io.github.psm8.kcalibi.photologging.domain.RecognisedFood
import io.github.psm8.kcalibi.photologging.domain.Recognition
import io.github.psm8.kcalibi.photologging.domain.SentLine
import kotlin.uuid.Uuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/** Reads every photo as [recognition], and answers updates and receipt lines as it is told. */
internal class FakePhotoServer : PhotoServer {
    val recognition =
        Recognition(
            Uuid.random(),
            RecognisedFood.UnknownMeal,
            null,
            isWithoutScale = false,
            hasPackaging = false,
        )
    var answer: (PhotoUpdate) -> Result<Unit, PhotoServerError> = { Ok() }

    var suggest: (List<SentLine>) -> Result<List<NameSuggestion>, PhotoServerError> = {
        Err(PhotoServerError.NoConnection)
    }

    /** The lines of each request for suggestions, and the foods sent with the last one. */
    val askedLines = mutableListOf<List<SentLine>>()
    var askedFoods: List<ListedFood> = emptyList()

    /** Holds back the answers to updates and lines until it is completed. */
    var gate = CompletableDeferred(Unit)

    /** The address and key of each photo sent. */
    val photosSentTo = mutableListOf<Pair<String, String>>()

    /** Every update received, also the ones not accepted. */
    val updates = mutableListOf<PhotoUpdate>()

    override suspend fun checkKey(credentials: PhotoServerCredentials.Decrypted) = error("Not used")

    override suspend fun recognise(
        credentials: PhotoServerCredentials.Decrypted,
        photo: ByteArray,
        foods: List<ListedFood>,
    ): Result<Recognition, PhotoServerError> {
        photosSentTo += credentials.address to credentials.key
        return Ok(recognition)
    }

    override suspend fun suggest(
        credentials: PhotoServerCredentials.Decrypted,
        lines: List<SentLine>,
        foods: List<ListedFood>,
    ): Result<List<NameSuggestion>, PhotoServerError> {
        askedLines += lines
        askedFoods = foods
        gate.await()
        return suggest(lines)
    }

    override suspend fun send(
        credentials: PhotoServerCredentials.Decrypted,
        update: PhotoUpdate,
    ): Result<Unit, PhotoServerError> {
        updates += update
        gate.await()
        return answer(update)
    }
}

internal class FakeCredentials(credentials: PhotoServerCredentials?) :
    PhotoServerCredentialsRepository {
    private val saved = MutableStateFlow(credentials)

    override fun observe() = saved

    override suspend fun save(credentials: PhotoServerCredentials?) {
        saved.value = credentials
    }
}

internal val testCredentials =
    PhotoServerCredentials(
        address = SoftwareEncrypted.encryptString("https://food.example", ReversingCrypto),
        key = SoftwareEncrypted.encryptString("secret", ReversingCrypto),
    )
