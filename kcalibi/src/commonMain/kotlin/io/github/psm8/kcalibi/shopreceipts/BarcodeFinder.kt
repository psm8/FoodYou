package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.openfoodfacts.application.OpenFoodFactsService
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsApiError
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProductId
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSettingsRepository
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

sealed interface BarcodeResult {
    data class Found(val hasCalories: Boolean, val hasPackSize: Boolean) : BarcodeResult

    data object NotFound : BarcodeResult

    /** Says nothing about the barcode, so it has to be looked up again. */
    data object Failed : BarcodeResult
}

/** Finds foods in Open Food Facts within its limit of requests. */
class BarcodeFinder(
    private val openFoodFacts: OpenFoodFactsService,
    private val settings: OpenFoodFactsSettingsRepository,
) {
    suspend fun find(barcode: Barcode): BarcodeResult {
        val id = OpenFoodFactsProductId(barcode.code)
        // The limiter gives up after a second, but a slot can take a minute to become free.
        repeat(MAX_ATTEMPTS) {
            val answer = openFoodFacts.observe(id).first { it !is RemoteData.Loading }
            when (answer) {
                is RemoteData.Success ->
                    return BarcodeResult.Found(
                        hasCalories = answer.value.nutritionFacts.energy.value != null,
                        hasPackSize = answer.value.packageQuantity != null,
                    )

                // Also the answer when the user has not allowed requests to Open Food Facts.
                RemoteData.NotFound ->
                    return if (settings.observe().first().remoteEnabled) BarcodeResult.NotFound
                    else BarcodeResult.Failed

                is RemoteData.Error ->
                    if (answer.error !is OpenFoodFactsApiError.RateLimitExceeded)
                        return BarcodeResult.Failed

                is RemoteData.Loading -> error("Filtered out above")
            }
            delay(RETRY_DELAY)
        }
        return BarcodeResult.Failed
    }

    private companion object {
        val RETRY_DELAY = 5.seconds
        const val MAX_ATTEMPTS = 15
    }
}
