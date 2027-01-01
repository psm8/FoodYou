package io.github.psm8.kcalibi.photologging.domain

import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * All that the photo server is told about a receipt line. It is sent and stored under these names,
 * so they must not change.
 *
 * @property barcode null when it means nothing outside the shop.
 * @property productNumber the shop's own number, only without a [barcode].
 * @property amount in kilograms when [perKilogram], otherwise in pieces.
 * @property price in PLN for one piece or a kilogram.
 */
@Serializable
data class SentLine(
    val shop: String,
    val name: String,
    val barcode: String? = null,
    val productNumber: String? = null,
    val amount: Double,
    val perKilogram: Boolean,
    val price: Double,
    val date: LocalDate,
)

/** What the user said a receipt line is. Sent and stored under these names, like [SentLine]. */
@Serializable
sealed interface LineAnswer {
    /** @property id the app's own, as in the list of foods sent with lines. */
    @Serializable
    @SerialName("listed")
    data class Listed(val id: String, val name: String) : LineAnswer

    /** @property id the one in the [database]. */
    @Serializable
    @SerialName("public")
    data class Public(
        val database: String,
        val id: String,
        val name: String,
        val brands: String? = null,
        val packSize: String? = null,
    ) : LineAnswer

    @Serializable @SerialName("not_food") data object NotFood : LineAnswer
}

const val OPEN_FOOD_FACTS = "open_food_facts"
const val SWISS_DATABASE = "swiss"
