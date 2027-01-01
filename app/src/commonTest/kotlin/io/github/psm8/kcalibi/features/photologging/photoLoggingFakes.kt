package io.github.psm8.kcalibi.features.photologging

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.FileUri
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.domain.crypto.encryptString
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipe
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import io.github.psm8.kcalibi.capabilities.foodtoadd.FoodToAdd
import io.github.psm8.kcalibi.capabilities.foodtoadd.toFoodToAdd
import io.github.psm8.kcalibi.photologging.domain.ListedFood
import io.github.psm8.kcalibi.photologging.domain.NameSuggestion
import io.github.psm8.kcalibi.photologging.domain.PhotoServer
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentials
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentialsRepository
import io.github.psm8.kcalibi.photologging.domain.PhotoServerError
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdate
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdateRepository
import io.github.psm8.kcalibi.photologging.domain.Recognition
import io.github.psm8.kcalibi.photologging.domain.ScalePhotoStorage
import io.github.psm8.kcalibi.photologging.domain.SentLine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet

/** Accepts [KEY] and answers every photo with [answer]. */
internal class FakePhotoServer(var answer: Result<Recognition, PhotoServerError>) : PhotoServer {
    /** The foods sent with each photo. */
    val listed = mutableListOf<List<ListedFood>>()

    /** Holds back the answers to photos sent from then on until it is completed. */
    var gate = CompletableDeferred(Unit)

    val updates = mutableListOf<PhotoUpdate>()
    var acceptsUpdates = true

    /** The answer to receipt lines, or null while the server cannot be reached. */
    var suggestions: List<NameSuggestion>? = null

    override suspend fun checkKey(credentials: PhotoServerCredentials.Decrypted) =
        if (credentials.key == KEY) Ok() else Err(PhotoServerError.WrongKey)

    override suspend fun recognise(
        credentials: PhotoServerCredentials.Decrypted,
        photo: ByteArray,
        foods: List<ListedFood>,
    ): Result<Recognition, PhotoServerError> {
        listed += foods
        val answer = answer
        gate.await()
        return answer
    }

    override suspend fun suggest(
        credentials: PhotoServerCredentials.Decrypted,
        lines: List<SentLine>,
        foods: List<ListedFood>,
    ) = suggestions?.let { Ok(it) } ?: Err(PhotoServerError.NoConnection)

    override suspend fun send(
        credentials: PhotoServerCredentials.Decrypted,
        update: PhotoUpdate,
    ): Result<Unit, PhotoServerError> {
        if (!acceptsUpdates) return Err(PhotoServerError.NoConnection)
        updates += update
        return Ok()
    }

    companion object {
        const val KEY = "secret"
    }
}

internal class FakeCredentialsRepository(credentials: PhotoServerCredentials? = null) :
    PhotoServerCredentialsRepository {
    val saved = MutableStateFlow(credentials)

    override fun observe() = saved

    override suspend fun save(credentials: PhotoServerCredentials?) {
        saved.value = credentials
    }
}

internal class FakePhotoUpdateRepository : PhotoUpdateRepository {
    val waiting = MutableStateFlow(emptyList<PhotoUpdate>())

    override fun observe() = waiting

    override suspend fun update(transform: (List<PhotoUpdate>) -> List<PhotoUpdate>) =
        waiting.update(transform)
}

internal class FakeScalePhotoStorage : ScalePhotoStorage {
    val photos = mutableMapOf<FoodDiaryEntryId, ByteArray>()

    /** Holds back storing a photo until it is completed, also with a failure. */
    var gate = CompletableDeferred(Unit)

    override suspend fun save(id: FoodDiaryEntryId, photo: ByteArray) {
        gate.await()
        photos[id] = photo
    }

    override suspend fun load(id: FoodDiaryEntryId) = photos.getValue(id)

    override fun resolve(id: FoodDiaryEntryId) = FileUri("/${id.id}")

    override suspend fun delete(id: FoodDiaryEntryId) {
        val _ = photos.remove(id)
    }

    override suspend fun deleteAllExcept(ids: Set<FoodDiaryEntryId>) {
        val _ = photos.keys.retainAll(ids)
    }
}

internal object ReversingCrypto : SoftwareCrypto {
    override fun encrypt(data: ByteArray) = data.reversedArray()

    override fun decrypt(data: ByteArray) = data.reversedArray()
}

internal fun credentials(crypto: SoftwareCrypto = ReversingCrypto) =
    PhotoServerCredentials(
        address = SoftwareEncrypted.encryptString("https://food.example", crypto),
        key = SoftwareEncrypted.encryptString(FakePhotoServer.KEY, crypto),
    )

/** A recipe as it is loaded for the form. */
internal fun recipe(
    name: String,
    servings: Double,
    ingredients: List<MeasuredFoodSnapshot>,
    readyWeight: Weight? = null,
): FoodToAdd =
    UserRecipe(
            id = UserRecipeId(),
            name = FoodName(fallback = name),
            note = null,
            image = null,
            servings = servings,
            components = ingredients,
            readyWeight = readyWeight,
        )
        .toFoodToAdd()

/** The real one can be opened only once in a process. */
internal class InMemoryPreferences : DataStore<Preferences> {
    override val data = MutableStateFlow(emptyPreferences())

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) =
        data.updateAndGet {
            transform(it)
        }
}
