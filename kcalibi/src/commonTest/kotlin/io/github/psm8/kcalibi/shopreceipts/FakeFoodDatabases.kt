package io.github.psm8.kcalibi.shopreceipts

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.domain.DeleteStrategy
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.NutrientValue.Companion.toNutrientValue
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.kilocalories
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.openfoodfacts.application.OpenFoodFactsService
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsCredentials
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProduct
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProductId
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsRepository
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSearchParameters
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSettings
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSettingsRepository
import com.maksimowiczm.foodyou.userproduct.application.UserProductService
import com.maksimowiczm.foodyou.userproduct.domain.UserProduct
import com.maksimowiczm.foodyou.userproduct.domain.UserProductBarcode
import com.maksimowiczm.foodyou.userproduct.domain.UserProductCommand
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import com.maksimowiczm.foodyou.userrecipe.application.UserRecipeService
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeCompositionRepository
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import io.github.psm8.kcalibi.fakes.ReversingCrypto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/** The user's own products and Open Food Facts, which answers what [answer] says. */
internal class FakeFoodDatabases(
    eventStore: EventStore,
    private val answer: suspend (barcode: String) -> RemoteData<OpenFoodFactsProduct>,
) {
    val settings = FakeOpenFoodFactsSettings()

    /** The barcodes that Open Food Facts was asked for. */
    val requests = mutableListOf<String>()

    private val ownIds = mutableMapOf<String, UserProductId>()
    val userProductService = UserProductService(eventStore, InMemoryEventNotifier())

    val openFoodFactsService =
        OpenFoodFactsService(
            object : OpenFoodFactsRepository {
                override fun observe(id: OpenFoodFactsProductId, remoteEnabled: Boolean) = flow {
                    emit(RemoteData.Loading(null))
                    if (!remoteEnabled) return@flow emit(RemoteData.NotFound)
                    requests += id.barcode
                    emit(answer(id.barcode))
                }

                override fun search(
                    parameters: OpenFoodFactsSearchParameters,
                    pageSize: Int,
                    remoteEnabled: Boolean,
                    credentials: OpenFoodFactsCredentials.Decrypted?,
                    onNewProduct: suspend (Set<OpenFoodFactsProduct>) -> Unit,
                ) = error("Not used")

                override fun count(parameters: OpenFoodFactsSearchParameters) = error("Not used")

                override suspend fun refresh(id: OpenFoodFactsProductId) = error("Not used")
            },
            settings,
            InMemoryEventNotifier(),
            ReversingCrypto,
            Logger,
        )

    val userRecipeService = UserRecipeService(eventStore, InMemoryEventNotifier(), NoRecipeParts)

    val finder =
        BarcodeFoodFinder(
            ownIds::get,
            userProductService,
            userRecipeService,
            openFoodFactsService,
            settings,
        )

    suspend fun addOwn(
        barcode: String,
        name: String,
        pack: String?,
        kcal: Double? = 50.0,
    ): UserProductId {
        val id = UserProductId()
        val product =
            UserProduct(
                id = id,
                name = FoodName(fallback = name),
                brand = null,
                barcode = UserProductBarcode(barcode),
                note = null,
                image = null,
                nutritionFacts = energy(kcal),
                servingQuantity = null,
                packageQuantity = pack?.let(AbsoluteQuantity::parseOrNull),
                isLiquid = false,
            )
        userProductService.handle(id, UserProductCommand.Create(product))
        ownIds[barcode] = id
        return id
    }

    suspend fun correctOwn(barcode: String, pack: String?, kcal: Double? = 50.0) =
        userProductService.handle(
            ownIds.getValue(barcode),
            UserProductCommand.Update {
                it.copy(
                    nutritionFacts = energy(kcal),
                    packageQuantity = pack?.let(AbsoluteQuantity::parseOrNull),
                )
            },
        )

    suspend fun deleteOwn(barcode: String) =
        userProductService.handle(
            ownIds.getValue(barcode),
            UserProductCommand.Remove(DeleteStrategy.Unlink),
        )
}

private object NoRecipeParts : UserRecipeCompositionRepository {
    override suspend fun findRecipesUsing(id: FoodSnapshotId.Tracked) = error("Not used")

    override fun observeAncestors(id: UserRecipeId) = error("Not used")

    override suspend fun saveReferences(
        id: UserRecipeId,
        trackedIds: Set<FoodSnapshotId.Tracked>,
    ) = error("Not used")

    override suspend fun removeReferences(id: UserRecipeId) = error("Not used")
}

internal class FakeOpenFoodFactsSettings : OpenFoodFactsSettingsRepository {
    private val settings = MutableStateFlow(OpenFoodFactsSettings(remoteEnabled = true))

    fun allowRequests(isAllowed: Boolean) = settings.update { it.copy(remoteEnabled = isAllowed) }

    override fun observe(): Flow<OpenFoodFactsSettings> = settings

    override suspend fun save(settings: OpenFoodFactsSettings) = error("Not used")

    override suspend fun update(transform: (OpenFoodFactsSettings) -> OpenFoodFactsSettings) =
        error("Not used")
}

internal fun publicProduct(
    barcode: String,
    name: String,
    kcal: Double?,
    pack: String?,
    serving: String? = null,
) =
    OpenFoodFactsProduct(
        id = OpenFoodFactsProductId(barcode),
        name = FoodName(fallback = name),
        brand = null,
        nutritionFacts = energy(kcal),
        servingQuantity = serving?.let(AbsoluteQuantity::parseOrNull),
        packageQuantity = pack?.let(AbsoluteQuantity::parseOrNull),
        thumbnail = null,
        image = null,
        source = "",
    )

private fun energy(kcal: Double?) = NutritionFacts(energy = kcal?.kilocalories.toNutrientValue())
