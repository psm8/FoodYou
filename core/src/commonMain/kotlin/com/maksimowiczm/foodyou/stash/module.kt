package com.maksimowiczm.foodyou.stash

import com.maksimowiczm.foodyou.common.event.di.eventHandlerOf
import com.maksimowiczm.foodyou.stash.application.StashFoodDataCentralSynchronizer
import com.maksimowiczm.foodyou.stash.application.StashFoodDiarySynchronizer
import com.maksimowiczm.foodyou.stash.application.StashOpenFoodFactsSynchronizer
import com.maksimowiczm.foodyou.stash.application.StashProductSynchronizer
import com.maksimowiczm.foodyou.stash.application.StashRecipeSynchronizer
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.BatchRepository
import com.maksimowiczm.foodyou.stash.infrastructure.room.RoomBatchRepository
import com.maksimowiczm.foodyou.stash.infrastructure.room.StashDatabase
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind

internal fun Module.stash() {
    single { get<StashDatabase>().batchDao }
    factoryOf(::RoomBatchRepository).bind<BatchRepository>()
    // Not a factory: the lock that runs commands one at a time lives in the instance.
    singleOf(::StashService)

    eventHandlerOf(::StashFoodDiarySynchronizer)
    eventHandlerOf(::StashFoodDataCentralSynchronizer)
    eventHandlerOf(::StashOpenFoodFactsSynchronizer)
    eventHandlerOf(::StashProductSynchronizer)
    eventHandlerOf(::StashRecipeSynchronizer)
}
