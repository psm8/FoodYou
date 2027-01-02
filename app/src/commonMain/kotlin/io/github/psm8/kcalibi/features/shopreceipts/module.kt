package io.github.psm8.kcalibi.features.shopreceipts

import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.SearchDao
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import io.github.psm8.kcalibi.capabilities.foodtoadd.FoodToAddLoader
import io.github.psm8.kcalibi.shopreceipts.FoodsToSuggest
import io.github.psm8.kcalibi.shopreceipts.OwnProductBarcodes
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.bind

internal fun Module.shopReceipts() {
    viewModel {
        val loader = get<FoodToAddLoader>()
        ShopReceiptsViewModel(
            get(),
            get(),
            get(),
            get(),
            loader::load,
            loader::findUserProduct,
        )
    }
    factoryOf(::FoodsToSuggestLoader).bind<FoodsToSuggest>()
    factory {
        val searchDao = get<SearchDao>()
        OwnProductBarcodes { searchDao.findProductIdByBarcode(it)?.let(::UserProductId) }
    }
}
