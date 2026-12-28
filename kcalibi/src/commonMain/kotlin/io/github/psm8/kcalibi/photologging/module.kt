package io.github.psm8.kcalibi.photologging

import com.maksimowiczm.foodyou.common.di.applicationCoroutineScope
import com.maksimowiczm.foodyou.common.event.di.eventHandlerOf
import io.github.psm8.kcalibi.photologging.application.DeletePhotosOfProductHandler
import io.github.psm8.kcalibi.photologging.application.DeletePhotosOfRecipeHandler
import io.github.psm8.kcalibi.photologging.application.LooseFoodFinder
import io.github.psm8.kcalibi.photologging.application.PhotoUpdateService
import io.github.psm8.kcalibi.photologging.application.ScalePhotoReader
import io.github.psm8.kcalibi.photologging.application.SendPhotoUpdatesOnAppLaunchHandler
import io.github.psm8.kcalibi.photologging.domain.PhotoServer
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentialsRepository
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdateRepository
import io.github.psm8.kcalibi.photologging.domain.ScalePhotoStorage
import io.github.psm8.kcalibi.photologging.infrastructure.FileKitScalePhotoStorage
import io.github.psm8.kcalibi.photologging.infrastructure.HttpPhotoServer
import io.github.psm8.kcalibi.photologging.infrastructure.PhotoServerCredentialsRepositoryImpl
import io.github.psm8.kcalibi.photologging.infrastructure.PhotoUpdateRepositoryImpl
import io.github.psm8.kcalibi.photologging.infrastructure.photoServerHttpClient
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
