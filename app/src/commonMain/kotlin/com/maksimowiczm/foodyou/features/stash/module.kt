package com.maksimowiczm.foodyou.features.stash

import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf

internal fun Module.stash() {
    factoryOf(::FoodToAddLoader)
    viewModel {
        val loader = get<FoodToAddLoader>()
        AddFoodsViewModel(get(), loader::load, loader::findUserProduct, get())
    }
    viewModelOf(::AddToStashViewModel)
    viewModelOf(::StashListViewModel)
    viewModelOf(::StashSourceViewModel)
}
