package com.maksimowiczm.foodyou.photologging

import com.maksimowiczm.foodyou.photologging.application.LooseFoodFinder
import com.maksimowiczm.foodyou.photologging.application.ScalePhotoReader
import com.maksimowiczm.foodyou.photologging.domain.PhotoServer
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentialsRepository
import com.maksimowiczm.foodyou.photologging.infrastructure.HttpPhotoServer
import com.maksimowiczm.foodyou.photologging.infrastructure.PhotoServerCredentialsRepositoryImpl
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
    factoryOf(::ScalePhotoReader)
    factoryOf(::LooseFoodFinder)
}
