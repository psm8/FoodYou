package com.maksimowiczm.foodyou.photologging.application

import com.maksimowiczm.foodyou.analytics.domain.AppLaunchedEvent
import com.maksimowiczm.foodyou.common.event.EventHandler

/** Sends the photo updates that were still waiting when the app was closed. */
class SendPhotoUpdatesOnAppLaunchHandler(private val photoUpdates: PhotoUpdateService) :
    EventHandler<AppLaunchedEvent> {
    override suspend fun handle(event: AppLaunchedEvent) = photoUpdates.sendWaiting()
}
