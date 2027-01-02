package io.github.psm8.kcalibi

import com.maksimowiczm.foodyou.common.di.applicationCoroutineScope
import com.maksimowiczm.foodyou.common.event.di.eventHandler
import com.maksimowiczm.foodyou.common.event.di.eventHandlerOf
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.ForgetDeletedFoodHandler
import io.github.psm8.kcalibi.assumedeating.PlanFoodAndLogSettledDaysOnAppLaunchHandler
import io.github.psm8.kcalibi.dailygoal.DailyGoalService
import io.github.psm8.kcalibi.packaging.PackagingWeightService
import io.github.psm8.kcalibi.photologging.photoLogging
import io.github.psm8.kcalibi.shopreceipts.shopReceipts
import io.github.psm8.kcalibi.stash.stash
import org.koin.core.module.dsl.factoryOf
import org.koin.dsl.module

val kcalibiModule = module {
    stash()
    photoLogging()
    shopReceipts()

    factoryOf(::AssumedEatingService)
    factoryOf(::DailyGoalService)
    factoryOf(::PackagingWeightService)
    eventHandlerOf(::ForgetDeletedFoodHandler)
    eventHandler {
        PlanFoodAndLogSettledDaysOnAppLaunchHandler(get(), applicationCoroutineScope(), get())
    }
}
