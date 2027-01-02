package io.github.psm8.kcalibi.features.assumedeating

import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.viewModelOf

internal fun Module.assumedEating() {
    factoryOf(::DayFoodQuery)
    factoryOf(::UnchosenUsePeriodsQuery)
    viewModelOf(::DishIngredientsViewModel)
    viewModelOf(::SkipViewModel)
    viewModelOf(::UsePlanViewModel)
}
