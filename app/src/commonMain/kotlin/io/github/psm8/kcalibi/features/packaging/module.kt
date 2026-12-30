package io.github.psm8.kcalibi.features.packaging

import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf

internal fun Module.packaging() {
    viewModelOf(::PackagingWeightViewModel)
}
