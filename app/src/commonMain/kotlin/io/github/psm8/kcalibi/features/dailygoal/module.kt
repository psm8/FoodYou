package io.github.psm8.kcalibi.features.dailygoal

import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf

internal fun Module.dailyGoal() {
    viewModelOf(::DailyGoalViewModel)
}
