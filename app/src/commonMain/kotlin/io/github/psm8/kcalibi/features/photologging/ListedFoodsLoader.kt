package io.github.psm8.kcalibi.features.photologging

import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.features.home.integration.HomeDao
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryPayload
import io.github.psm8.kcalibi.capabilities.foodtoadd.FoodToAdd
import io.github.psm8.kcalibi.capabilities.foodtoadd.FoodToAddLoader
import io.github.psm8.kcalibi.photologging.domain.listedFoodIds
import io.github.psm8.kcalibi.stash.application.StashService
import kotlinx.coroutines.flow.first

/** Loads the listed foods, likeliest first. */
internal class ListedFoodsLoader(
    private val stashService: StashService,
    private val appProfileManager: AppProfileManager,
    private val homeDao: HomeDao,
    private val foodLoader: FoodToAddLoader,
) {
    suspend fun load(): List<FoodToAdd> {
        val profile = appProfileManager.observeAppProfile().first()
        val ids =
            listedFoodIds(
                stash = stashService.observeBatches().first().map { it.snapshot.id },
                favorites = profile.favoriteFoods,
                recentlyLogged =
                    homeDao
                        .loadLatest(profile.id.value, LATEST_ENTRIES)
                        .map { it.payload }
                        .filterIsInstance<HomeEntryPayload.FoodDiaryEntry>()
                        .map { it.snapshot.id },
            )
        // Without the food nothing could be logged. The user can still pick one left out by hand.
        return foodLoader.loadAvailable(ids)
    }

    private companion object {
        /** The same foods are logged again and again, so many entries hold few foods. */
        const val LATEST_ENTRIES = 200
    }
}
