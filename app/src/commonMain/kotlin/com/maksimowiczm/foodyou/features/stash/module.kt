package com.maksimowiczm.foodyou.features.stash

import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf

internal fun Module.stash() {
    viewModelOf(::AddToStashViewModel)
    viewModelOf(::StashListViewModel)
}
