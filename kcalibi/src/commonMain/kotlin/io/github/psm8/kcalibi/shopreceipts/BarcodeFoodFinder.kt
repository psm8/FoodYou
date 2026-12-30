package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.RemoteData
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.barcodeForms
import com.maksimowiczm.foodyou.openfoodfacts.application.OpenFoodFactsService
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsApiError
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsProductId
import com.maksimowiczm.foodyou.openfoodfacts.domain.OpenFoodFactsSettingsRepository
import com.maksimowiczm.foodyou.openfoodfacts.domain.toSnapshot
import com.maksimowiczm.foodyou.userproduct.application.UserProductService
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import com.maksimowiczm.foodyou.userproduct.domain.toSnapshot
import com.maksimowiczm.foodyou.userproduct.domain.toUserProductId
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.io.IOException

/** The user's own products, which the app keeps in a database of its own. */
fun interface OwnProductBarcodes {
    suspend fun find(barcode: String): UserProductId?
}

/** Both sizes are null when unknown. */
internal data class FoundFood(
    val food: FoodSnapshot,
    val servingQuantity: AbsoluteQuantity?,
    val packageQuantity: AbsoluteQuantity?,
)

internal sealed interface BarcodeLookup {
    /** @property food null when no database has the barcode. */
    data class Answered(val food: FoundFood?) : BarcodeLookup

    /** Says nothing about the barcode, so it has to be looked up again. */
    data object Failed : BarcodeLookup

    /** Any other barcode would fail too. */
    data object NoConnection : BarcodeLookup
}

/** Finds foods by barcode, in Open Food Facts within its limit of requests. */
internal class BarcodeFoodFinder(
    private val ownProductBarcodes: OwnProductBarcodes,
    private val userProductService: UserProductService,
    private val openFoodFactsService: OpenFoodFactsService,
    private val openFoodFactsSettings: OpenFoodFactsSettingsRepository,
) {
    suspend fun findOwn(barcode: Barcode): FoundFood? {
        val id =
            barcodeForms(barcode.code).firstNotNullOfOrNull { ownProductBarcodes.find(it) }
                ?: return null
        return loadOwn(id)
    }

    private suspend fun loadOwn(id: UserProductId): FoundFood? =
        userProductService.observe(id).first()?.let {
            FoundFood(it.toSnapshot(), it.servingQuantity, it.packageQuantity)
        }

    /** Null when it is not an own product, or deleted. */
    suspend fun reloadOwn(id: FoodSnapshotId): FoundFood? =
        (id as? FoodSnapshotId.UserProduct)?.let { loadOwn(it.toUserProductId()) }

    suspend fun findPublic(barcode: Barcode): BarcodeLookup {
        val id = OpenFoodFactsProductId(barcode.code)
        // The limiter gives up after a second, but a slot can take a minute to become free.
        repeat(MAX_ATTEMPTS) {
            when (
                val answer = openFoodFactsService.observe(id).first { it !is RemoteData.Loading }
            ) {
                is RemoteData.Success ->
                    return BarcodeLookup.Answered(
                        FoundFood(
                            answer.value.toSnapshot(),
                            answer.value.servingQuantity,
                            answer.value.packageQuantity,
                        )
                    )

                // Also the answer when the user does not allow requests to Open Food Facts.
                RemoteData.NotFound ->
                    return if (openFoodFactsSettings.observe().first().remoteEnabled)
                        BarcodeLookup.Answered(null)
                    else BarcodeLookup.Failed

                is RemoteData.Error -> {
                    val error = answer.error
                    if (error !is OpenFoodFactsApiError.RateLimitExceeded)
                        return if (error.cause is IOException) BarcodeLookup.NoConnection
                        else BarcodeLookup.Failed
                }

                is RemoteData.Loading -> error("Filtered out above")
            }
            delay(RETRY_DELAY)
        }
        return BarcodeLookup.Failed
    }

    private companion object {
        val RETRY_DELAY = 5.seconds
        const val MAX_ATTEMPTS = 15
    }
}
