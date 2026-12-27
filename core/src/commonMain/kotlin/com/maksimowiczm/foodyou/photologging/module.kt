package com.maksimowiczm.foodyou.photologging

import com.maksimowiczm.foodyou.common.di.applicationCoroutineScope
import com.maksimowiczm.foodyou.common.event.di.eventHandlerOf
import com.maksimowiczm.foodyou.photologging.application.DeletePhotosOfProductHandler
import com.maksimowiczm.foodyou.photologging.application.DeletePhotosOfRecipeHandler
import com.maksimowiczm.foodyou.photologging.application.LooseFoodFinder
import com.maksimowiczm.foodyou.photologging.application.PhotoUpdateService
import com.maksimowiczm.foodyou.photologging.application.ScalePhotoReader
import com.maksimowiczm.foodyou.photologging.application.SendPhotoUpdatesOnAppLaunchHandler
import com.maksimowiczm.foodyou.photologging.domain.PhotoServer
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentialsRepository
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdateRepository
import com.maksimowiczm.foodyou.photologging.domain.ScalePhotoStorage
import com.maksimowiczm.foodyou.photologging.infrastructure.FileKitScalePhotoStorage
import com.maksimowiczm.foodyou.photologging.infrastructure.HttpPhotoServer
import com.maksimowiczm.foodyou.photologging.infrastructure.PhotoServerCredentialsRepositoryImpl
import com.maksimowiczm.foodyou.photologging.infrastructure.PhotoUpdateRepositoryImpl
import com.maksimowiczm.foodyou.photologging.infrastructure.photoServerHttpClient
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.onClose

private val httpClientQualifier = named("PhotoServerHttpClient")

internal fun Module.photoLogging() {
    single(httpClientQualifier) { photoServerHttpClient() }.onClose { it?.close() }
    factory { HttpPhotoServer(get(httpClientQualifier), get()) }.bind<PhotoServer>()
    factoryOf(::PhotoServerCredentialsRepositoryImpl).bind<PhotoServerCredentialsRepository>()
    factoryOf(::PhotoUpdateRepositoryImpl).bind<PhotoUpdateRepository>()
    factoryOf(::FileKitScalePhotoStorage).bind<ScalePhotoStorage>()
    // Not a factory: its locks and the retry live in the instance.
    single { PhotoUpdateService(get(), get(), get(), get(), get(), applicationCoroutineScope()) }
    factoryOf(::ScalePhotoReader)
    factoryOf(::LooseFoodFinder)

    eventHandlerOf(::DeletePhotosOfProductHandler)
    eventHandlerOf(::DeletePhotosOfRecipeHandler)
    eventHandlerOf(::SendPhotoUpdatesOnAppLaunchHandler)
}
