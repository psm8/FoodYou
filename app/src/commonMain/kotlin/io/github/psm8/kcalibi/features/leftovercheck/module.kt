package io.github.psm8.kcalibi.features.leftovercheck

import kotlin.time.Clock
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel

internal fun Module.leftoverCheck() {
    viewModel { LeftoverCheckViewModel(get(), get(), get(), now = Clock.System::now) }
}
