package io.github.psm8.kcalibi.assumedeating

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.analytics.domain.AppLaunchedEvent
import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.common.extension.observe
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Gives food without a use plan one and logs settled days, when the app is opened and whenever the
 * date changes while it is running.
 */
class PlanFoodAndLogSettledDaysOnAppLaunchHandler(
    private val assumedEatingService: AssumedEatingService,
    private val scope: CoroutineScope,
    private val logger: Logger,
    private val clock: Clock = Clock.System,
) : EventHandler<AppLaunchedEvent> {
    // In the scope, because this never ends and the next events would wait for it.
    override suspend fun handle(event: AppLaunchedEvent) {
        val _ = scope.launch {
            // Every minute and not at midnight, because the phone can sleep or change its
            // time zone. The zone is read each time for the same reason.
            clock
                .observe(interval = 1.minutes)
                .distinctUntilChangedBy {
                    it.toLocalDateTime(TimeZone.currentSystemDefault()).date
                }
                .collect { at ->
                    tryTo("plan food without a use plan") {
                        assumedEatingService.planFoodWithoutUsePlan(at)
                    }
                    tryTo("log the assumed food of settled days") {
                        assumedEatingService.logSettledDays(at)
                    }
                }
        }
    }

    private suspend fun tryTo(job: String, run: suspend () -> Unit) {
        try {
            run()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The next day or start of the app does it too.
            logger.e(e) { "Could not $job" }
        }
    }
}
