package io.github.psm8.kcalibi.features.shopreceipts

import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.SearchDao
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.getOrNull
import com.maksimowiczm.foodyou.common.infrastructure.room.FoodNameMapper
import com.maksimowiczm.foodyou.common.infrastructure.room.QuantityMapper
import com.maksimowiczm.foodyou.features.home.integration.HomeDao
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryPayload
import io.github.psm8.kcalibi.capabilities.foodtoadd.FoodToAddLoader
import io.github.psm8.kcalibi.photologging.domain.ListedFood
import io.github.psm8.kcalibi.photologging.domain.toFoodSnapshotId
import io.github.psm8.kcalibi.shopreceipts.FoodsToSuggest
import io.github.psm8.kcalibi.shopreceipts.UsedFood
import io.github.psm8.kcalibi.shopreceipts.foodsToSuggest
import io.github.psm8.kcalibi.shopreceipts.listedFoodOrNull
import io.github.psm8.kcalibi.stash.application.StashService
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** Loads what the photo server can suggest for receipt lines. */
internal class FoodsToSuggestLoader(
    private val searchDao: SearchDao,
    private val stashService: StashService,
    private val homeDao: HomeDao,
    private val appProfileManager: AppProfileManager,
    private val foodLoader: FoodToAddLoader,
) : FoodsToSuggest {
    override suspend fun load(): List<ListedFood> {
        val profile = appProfileManager.observeAppProfile().first()
        val inStash =
            stashService.observeBatches().first().map { UsedFood(it.snapshot, it.addedAt) }
        val used = inStash + loadLogged(profile.id.value)
        val usedIds = used.map { it.food.id }.toSet()
        // Own products are all listed anyway.
        val favorites =
            profile.favoriteFoods
                .map { it.toFoodSnapshotId() }
                .filter { it !is FoodSnapshotId.UserProduct && it !in usedIds }
        return foodsToSuggest(loadOwn(), used, loadFavorites(favorites))
    }

    private suspend fun loadOwn(): List<ListedFood> =
        searchDao.loadProducts().mapNotNull { product ->
            listedFoodOrNull(
                FoodSnapshotId.UserProduct(checkNotNull(product.productId)),
                FoodNameMapper.toFoodName(product.name),
                product.brand,
                product.packageSize?.let(QuantityMapper::toAbsoluteQuantity),
            )
        }

    private suspend fun loadLogged(profileId: Uuid): List<UsedFood> =
        homeDao.loadLatest(profileId, LATEST_ENTRIES).mapNotNull { entry ->
            (entry.payload as? HomeEntryPayload.FoodDiaryEntry)?.let {
                val eatenAt = LocalDateTime(entry.date, entry.time)
                UsedFood(it.snapshot, eatenAt.toInstant(TimeZone.currentSystemDefault()))
            }
        }

    /** Only their IDs are stored. Left out are those whose download fails or takes too long. */
    private suspend fun loadFavorites(ids: List<FoodSnapshotId.Tracked>): List<ListedFood> =
        coroutineScope {
            ids.map {
                    async { withTimeoutOrNull(LOAD_TIMEOUT) { foodLoader.load(it).getOrNull() } }
                }
                .awaitAll()
                .zip(ids) { food, id ->
                    food?.snapshot?.let {
                        listedFoodOrNull(
                            id,
                            it.name,
                            it.snapshot.brand,
                            it.quantity.packageQuantity,
                        )
                    }
                }
                .filterNotNull()
        }

    private companion object {
        /** The same foods are logged again and again, so many entries hold few foods. */
        const val LATEST_ENTRIES = 1000

        val LOAD_TIMEOUT = 5.seconds
    }
}
