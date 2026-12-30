package io.github.psm8.kcalibi.stash

import com.maksimowiczm.foodyou.common.event.di.eventHandlerOf
import io.github.psm8.kcalibi.stash.application.StashFoodDataCentralSynchronizer
import io.github.psm8.kcalibi.stash.application.StashFoodDiarySynchronizer
import io.github.psm8.kcalibi.stash.application.StashOpenFoodFactsSynchronizer
import io.github.psm8.kcalibi.stash.application.StashProductSynchronizer
import io.github.psm8.kcalibi.stash.application.StashRecipeSynchronizer
import io.github.psm8.kcalibi.stash.application.StashService
import io.github.psm8.kcalibi.stash.domain.BatchRepository
import io.github.psm8.kcalibi.stash.infrastructure.room.RoomBatchRepository
import io.github.psm8.kcalibi.stash.infrastructure.room.StashDatabase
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
