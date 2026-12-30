package com.maksimowiczm.foodyou.photologging

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.domain.crypto.encryptString
import com.maksimowiczm.foodyou.photologging.domain.ListedFood
import com.maksimowiczm.foodyou.photologging.domain.PhotoServer
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentials
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentialsRepository
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdate
import com.maksimowiczm.foodyou.photologging.domain.RecognisedFood
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import kotlin.uuid.Uuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.updateAndGet

/** Reads every photo as [recognition] and answers every update with [answer]. */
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

    /** Holds back the answers to updates until it is completed. */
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

internal object ReversingCrypto : SoftwareCrypto {
    override fun encrypt(data: ByteArray) = data.reversedArray()

    override fun decrypt(data: ByteArray): ByteArray {
        require(data.isNotEmpty()) { "Encrypted with another key" }
        return data.reversedArray()
    }
}

internal class InMemoryPreferences : DataStore<Preferences> {
    override val data = MutableStateFlow(emptyPreferences())

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) =
        data.updateAndGet {
            transform(it)
        }
}
