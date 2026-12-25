package com.maksimowiczm.foodyou.features.stash

import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf

internal fun Module.stash() {
    factoryOf(::FoodToAddLoader)
    viewModel { AddFoodsViewModel(get(), get<FoodToAddLoader>()::load, get()) }
    viewModelOf(::AddToStashViewModel)
    viewModelOf(::StashListViewModel)
}
