package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.shared.ui.extension.now
import kotlinx.datetime.LocalDateTime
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
    viewModel { CorrectAmountViewModel(get(), get(), get(), get(), now = { LocalDateTime.now() }) }
    viewModelOf(::StashListViewModel)
    viewModelOf(::StashSourceViewModel)
}
