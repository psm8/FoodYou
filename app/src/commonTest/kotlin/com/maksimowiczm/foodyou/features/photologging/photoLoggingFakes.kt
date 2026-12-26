package com.maksimowiczm.foodyou.features.photologging

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.capabilities.foodtoadd.foodToAdd
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareEncrypted
import com.maksimowiczm.foodyou.common.domain.crypto.encryptString
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.photologging.domain.ListedFood
import com.maksimowiczm.foodyou.photologging.domain.PhotoServer
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentials
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentialsRepository
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipe
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import com.maksimowiczm.foodyou.userrecipe.domain.toSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.updateAndGet

/** Accepts [KEY] and answers every photo with [answer]. */
internal class FakePhotoServer(var answer: Result<Recognition, PhotoServerError>) : PhotoServer {
    /** The foods sent with each photo. */
    val listed = mutableListOf<List<ListedFood>>()

    override suspend fun checkKey(credentials: PhotoServerCredentials.Decrypted) =
        if (credentials.key == KEY) Ok() else Err(PhotoServerError.WrongKey)

    override suspend fun recognise(
        credentials: PhotoServerCredentials.Decrypted,
        photo: ByteArray,
        foods: List<ListedFood>,
    ): Result<Recognition, PhotoServerError> {
        listed += foods
        return answer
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
): FoodToAdd {
    val recipe =
        UserRecipe(
            id = UserRecipeId(),
            name = FoodName(fallback = name),
            note = null,
            image = null,
            servings = servings,
            components = ingredients,
        )
    return foodToAdd(
            food = recipe.toSnapshot(),
            servingQuantity = recipe.servingWeight.toAbsoluteQuantity(),
            packageQuantity = recipe.totalWeight.toAbsoluteQuantity(),
            isLiquid = false,
        )
        .copy(readyWeight = readyWeight)
}

/** The real one can be opened only once in a process. */
internal class InMemoryPreferences : DataStore<Preferences> {
    override val data = MutableStateFlow(emptyPreferences())

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) =
        data.updateAndGet {
            transform(it)
        }
}
