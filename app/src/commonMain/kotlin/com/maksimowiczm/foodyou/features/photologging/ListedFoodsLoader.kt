package com.maksimowiczm.foodyou.features.photologging

import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAdd
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAddLoader
import com.maksimowiczm.foodyou.common.getOrNull
import com.maksimowiczm.foodyou.features.home.integration.HomeDao
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryPayload
import com.maksimowiczm.foodyou.photologging.domain.listedFoodIds
import com.maksimowiczm.foodyou.stash.application.StashService
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Loads the listed foods, likeliest first. */
internal class ListedFoodsLoader(
    private val stashService: StashService,
    private val appProfileManager: AppProfileManager,
    private val homeDao: HomeDao,
    private val foodLoader: FoodToAddLoader,
) {
    suspend fun load(): List<FoodToAdd> = coroutineScope {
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
        // Left out are deleted foods and those whose download fails or takes too long: without the
        // food nothing could be logged. The user can still pick it by hand.
        ids.map { async { withTimeoutOrNull(LOAD_TIMEOUT) { foodLoader.load(it).getOrNull() } } }
            .awaitAll()
            .filterNotNull()
    }

    private companion object {
        /** The same foods are logged again and again, so many entries hold few foods. */
        const val LATEST_ENTRIES = 200

        /** A food missing on the phone is downloaded, which must not hold back the photo. */
        val LOAD_TIMEOUT = 5.seconds
    }
}
