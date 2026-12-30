package io.github.psm8.kcalibi.features.shopreceipts

import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.SearchDao
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import io.github.psm8.kcalibi.shopreceipts.OwnProductBarcodes
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf

internal fun Module.shopReceipts() {
    viewModelOf(::ShopReceiptsViewModel)
    factory {
        val searchDao = get<SearchDao>()
        OwnProductBarcodes { searchDao.findProductIdByBarcode(it)?.let(::UserProductId) }
    }
}
