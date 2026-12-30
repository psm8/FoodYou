package com.maksimowiczm.foodyou.capabilities

import com.maksimowiczm.foodyou.capabilities.foodbrowsing.foodBrowsing
import com.maksimowiczm.foodyou.capabilities.fooddetails.foodDetails
import com.maksimowiczm.foodyou.capabilities.theme.theme
import com.maksimowiczm.foodyou.swissfoodcomposition.compose.swissFoodComposition
import io.github.psm8.kcalibi.capabilities.foodtoadd.foodToAdd
import org.koin.dsl.module

val capabilitiesModule = module {
    foodBrowsing()
    foodDetails()
    foodToAdd()
    theme()
    swissFoodComposition()
}
