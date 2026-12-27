package io.github.psm8.kcalibi

import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import org.koin.core.module.dsl.factoryOf
import org.koin.dsl.module

val kcalibiModule = module { factoryOf(::AssumedEatingService) }
