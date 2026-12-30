package io.github.psm8.kcalibi.capabilities.foodtoadd

import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf

fun Module.foodToAdd() {
    factoryOf(::FoodToAddLoader)
}
