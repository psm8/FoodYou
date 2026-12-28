package io.github.psm8.kcalibi.features.stash

import com.maksimowiczm.foodyou.shared.ui.extension.now
import io.github.psm8.kcalibi.capabilities.foodtoadd.FoodToAddLoader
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
