package com.maksimowiczm.foodyou.features.photologging

import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.StringResource

internal val PhotoServerError.message: StringResource
    get() =
        when (this) {
            PhotoServerError.NotSetUp -> Res.string.error_photo_server_not_set_up
            PhotoServerError.WrongKey -> Res.string.error_photo_server_wrong_key
            PhotoServerError.DailyLimitReached -> Res.string.error_photo_server_daily_limit
            PhotoServerError.NoConnection -> Res.string.error_photo_server_no_connection
            PhotoServerError.Refused,
            PhotoServerError.ServerFailed -> Res.string.error_photo_server_failed
        }
