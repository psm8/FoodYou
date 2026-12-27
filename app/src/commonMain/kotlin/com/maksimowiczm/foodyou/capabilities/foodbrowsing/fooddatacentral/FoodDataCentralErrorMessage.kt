package com.maksimowiczm.foodyou.capabilities.foodbrowsing.fooddatacentral

import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralApiError
import foodyou.app.generated.resources.*
import org.jetbrains.compose.resources.StringResource

/** Null for a missing product, which is no failure of the search. */
internal val FoodDataCentralApiError.messageOrNull: StringResource?
    get() =
        when (this) {
            is FoodDataCentralApiError.ProductNotFound -> null

            is FoodDataCentralApiError.ApiKeyDisabled,
            is FoodDataCentralApiError.ApiKeyInvalid,
            is FoodDataCentralApiError.ApiKeyIsMissing,
            is FoodDataCentralApiError.ApiKeyUnauthorized -> Res.string.error_api_key_is_invalid

            is FoodDataCentralApiError.ApiKeyUnverified -> Res.string.error_usda_not_verified

            is FoodDataCentralApiError.RateLimitExceeded -> Res.string.error_usda_rate_limit
        }
