package io.github.psm8.kcalibi.features.assumedeating

import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.features.home.integration.HomeDao
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryEntity
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.AssumedPortion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate

data class DayFood(val logged: List<HomeEntryEntity>, val assumed: List<AssumedPortion>)

/**
 * Every view that adds up a day reads it here. Diary entries alone show too little, see ADR-0002.
 */
class DayFoodQuery(
    private val homeDao: HomeDao,
    private val assumedEatingService: AssumedEatingService,
) {
    fun observe(profileId: ProfileId, date: LocalDate): Flow<DayFood> =
        combine(
            homeDao.observeEntries(profileId.value, date),
            assumedEatingService.observePortions(profileId, date),
            ::DayFood,
        )

    /** The food of each of the [dates]. */
    fun observe(profileId: ProfileId, dates: Set<LocalDate>): Flow<Map<LocalDate, DayFood>> =
        combine(dates.map { date -> observe(profileId, date).map { date to it } }) { it.toMap() }
}
