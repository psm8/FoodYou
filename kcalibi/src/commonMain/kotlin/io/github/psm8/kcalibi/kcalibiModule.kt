package io.github.psm8.kcalibi

import com.maksimowiczm.foodyou.common.event.di.eventHandlerOf
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.ForgetDeletedFoodHandler
import org.koin.core.module.dsl.factoryOf
import org.koin.dsl.module

val kcalibiModule = module {
    factoryOf(::AssumedEatingService)
    eventHandlerOf(::ForgetDeletedFoodHandler)
}
