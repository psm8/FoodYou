package io.github.psm8.kcalibi.features.shopreceipts

import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf

internal fun Module.shopReceipts() {
    viewModelOf(::BiedronkaTestViewModel)
}
