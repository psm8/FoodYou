package io.github.psm8.kcalibi.features.shopreceipts

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.app.TestOpenFoodFactsSettingsRepository
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.domain.crypto.SoftwareCrypto
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.NutrientValue.Companion.toNutrientValue
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.kilocalories
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.common.event.InMemoryEventNotifier
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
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
import io.github.psm8.kcalibi.features.photologging.FakeCredentialsRepository
import io.github.psm8.kcalibi.features.photologging.FakePhotoServer
import io.github.psm8.kcalibi.features.photologging.ReversingCrypto
import io.github.psm8.kcalibi.features.stash.FakeBatchRepository
import io.github.psm8.kcalibi.features.stash.FakeEventStore
import io.github.psm8.kcalibi.features.stash.NoReferences
import io.github.psm8.kcalibi.photologging.domain.PhotoServer
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentialsRepository
import io.github.psm8.kcalibi.photologging.domain.PhotoServerError
import io.github.psm8.kcalibi.shopreceipts.FoodsToSuggest
import io.github.psm8.kcalibi.shopreceipts.OwnProductBarcodes
import io.github.psm8.kcalibi.stash.domain.BatchRepository
import kotlinx.coroutines.flow.flowOf
import org.koin.dsl.module

/** Yoghurt of 400 g with 60 kcal in 100 g. */
internal val ownYoghurt =
    UserProduct(
        id = UserProductId(),
        name = FoodName(fallback = "Yoghurt"),
        brand = null,
        barcode = UserProductBarcode("5900000000001"),
        note = null,
        image = null,
        nutritionFacts = NutritionFacts(energy = 60.kilocalories.toNutrientValue()),
        servingQuantity = null,
        packageQuantity = 400.grams.toAbsoluteQuantity(),
        isLiquid = false,
    )

/** What the food of receipts needs besides `kcalibiModule`. The only product is [ownYoghurt]. */
internal fun receiptFoodFakes(eventStore: FakeEventStore) = module {
    single<EventStore> { eventStore }
    single<EventNotifier> { InMemoryEventNotifier() }
    single<SoftwareCrypto> { ReversingCrypto }
    single<Logger> { Logger }
    single<BatchRepository> { FakeBatchRepository() }
    single { MealPlanService(get(), get()) }
    single { AccountService(get(), get()) }
    single { FoodDiaryService(get(), get(), NoReferences, NoReferences) }
    single { UserProductService(get(), get()) }
    single { UserRecipeService(get(), get(), NoRecipeParts) }
    single<OpenFoodFactsSettingsRepository> {
        TestOpenFoodFactsSettingsRepository(OpenFoodFactsSettings(remoteEnabled = false))
    }
    single { OpenFoodFactsService(NoOpenFoodFacts, get(), get(), get(), get()) }
    single { FoodsToSuggest { emptyList() } }
    // Without credentials it is never asked.
    single<PhotoServer> { FakePhotoServer(Err(PhotoServerError.NotSetUp)) }
    single<PhotoServerCredentialsRepository> { FakeCredentialsRepository() }
    single {
        val userProductService = get<UserProductService>()
        OwnProductBarcodes { barcode ->
            ownYoghurt.id
                .takeIf { barcode == ownYoghurt.barcode?.value }
                ?.also { userProductService.handle(it, UserProductCommand.Create(ownYoghurt)) }
        }
    }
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

private object NoOpenFoodFacts : OpenFoodFactsRepository {
    override fun observe(id: OpenFoodFactsProductId, remoteEnabled: Boolean) =
        flowOf(RemoteData.NotFound)

    override fun search(
        parameters: OpenFoodFactsSearchParameters,
        pageSize: Int,
        remoteEnabled: Boolean,
        credentials: OpenFoodFactsCredentials.Decrypted?,
        onNewProduct: suspend (Set<OpenFoodFactsProduct>) -> Unit,
    ) = error("Not used")

    override fun count(parameters: OpenFoodFactsSearchParameters) = error("Not used")

    override suspend fun refresh(id: OpenFoodFactsProductId) = error("Not used")
}
