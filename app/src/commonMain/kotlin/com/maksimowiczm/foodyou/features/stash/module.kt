package com.maksimowiczm.foodyou.features.stash

import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAddLoader
import com.maksimowiczm.foodyou.shared.ui.extension.now
import kotlinx.datetime.LocalDateTime
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf

internal fun Module.stash() {
    viewModel {
        val loader = get<FoodToAddLoader>()
        AddFoodsViewModel(get(), get(), loader::load, loader::findUserProduct, get())
    }
    viewModelOf(::AddToStashViewModel)
    viewModel {
        BatchDialogViewModel(get(), get(), get(), get(), get(), now = { LocalDateTime.now() })
    }
    viewModelOf(::StashListViewModel)
    viewModelOf(::StashSourceViewModel)
}
