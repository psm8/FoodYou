package com.maksimowiczm.foodyou.features.photologging

import com.maksimowiczm.foodyou.features.stash.FoodToAddLoader
import com.maksimowiczm.foodyou.shared.ui.extension.now
import kotlinx.datetime.LocalDateTime
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf

internal fun Module.photoLogging() {
    factoryOf(::KnownFoodsLoader)
    viewModel {
        val loader = get<FoodToAddLoader>()
        ScalePhotoViewModel(
            get(),
            get<KnownFoodsLoader>()::load,
            loader::load,
            loader::findUserProduct,
            get(),
            get(),
            get(),
            get(),
            now = { LocalDateTime.now() },
        )
    }
    viewModelOf(::PhotoServerViewModel)
}
