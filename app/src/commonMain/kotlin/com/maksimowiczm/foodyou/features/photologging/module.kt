package com.maksimowiczm.foodyou.features.photologging

import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAddLoader
import com.maksimowiczm.foodyou.photologging.application.LooseFoodFinder
import com.maksimowiczm.foodyou.shared.ui.extension.now
import kotlinx.datetime.LocalDateTime
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf

internal fun Module.photoLogging() {
    factoryOf(::ListedFoodsLoader)
    viewModel {
        val loader = get<FoodToAddLoader>()
        ScalePhotoViewModel(
            get(),
            get(),
            get(),
            get<ListedFoodsLoader>()::load,
            loader::load,
            loader::findUserProduct,
            get<LooseFoodFinder>()::find,
            get(),
            get(),
            get(),
            get(),
            get(),
            isLeftoverCheck = get(),
            now = { LocalDateTime.now() },
        )
    }
    viewModelOf(::PhotoServerViewModel)
}
