package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.infrastructure.room.FoodSnapshotIdConverter
import io.github.psm8.kcalibi.photologging.domain.ListedFood
import io.github.psm8.kcalibi.receiptmatching.LineAnswer
import io.github.psm8.kcalibi.receiptmatching.OPEN_FOOD_FACTS
import io.github.psm8.kcalibi.receiptmatching.SWISS_DATABASE
import io.github.psm8.kcalibi.receiptmatching.SentLine
import io.github.psm8.kcalibi.stash.domain.food
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

// What the photo server accepts. It refuses a whole request for one value out of range.
private const val MAX_LINE_TEXT = 200
private const val MAX_FOOD_TEXT = 1000
private const val MAX_FOODS = 1000
private const val LONGEST_BARCODE = 14
private val AMOUNTS = 0.001..10_000.0
private val PRICES = 0.01..100_000.0
private val EARLIEST_DATE = LocalDate(2000, 1, 1)

private val UNSEEN =
    setOf(
        CharCategory.CONTROL,
        CharCategory.FORMAT,
        CharCategory.LINE_SEPARATOR,
        CharCategory.PARAGRAPH_SEPARATOR,
        // Cutting a text can leave half of an emoji, which no name needs.
        CharCategory.SURROGATE,
    )

/** Null when nothing is left that can be read. */
private fun String.readable(maxLength: Int): String? = map {
    if (it.category in UNSEEN) ' ' else it
}
    .joinToString("")
    .trim()
    .take(maxLength)
    .ifBlank { null }

/**
 * Null when the photo server would refuse the line, such as one that cost nothing.
 *
 * @param date the day on the receipt.
 */
internal fun ReceiptLine.toSentLine(shop: Shop, date: LocalDate): SentLine? {
    val name = name.readable(MAX_LINE_TEXT) ?: return null
    if (amount !in AMOUNTS || date < EARLIEST_DATE) return null
    val unitPrice = price.grosze / 100.0 / amount
    if (unitPrice !in PRICES) return null

    val sentBarcode =
        publicBarcode?.longestForm?.code?.takeIf {
            // The server tells numbers of a shop without the zeros in front.
            it.length <= LONGEST_BARCODE && !Barcode(it.trimStart('0')).isOfShop
        }
    return SentLine(
        shop =
            when (shop) {
                Shop.Biedronka -> "biedronka"
            },
        name = name,
        barcode = sentBarcode,
        productNumber = if (sentBarcode == null) barcode?.code?.readable(MAX_LINE_TEXT) else null,
        amount = amount,
        perKilogram = isWeighed,
        price = unitPrice,
        date = date,
    )
}

/** Null for a food without a name that can be read or an ID. */
internal fun ProductMatch.toLineAnswer(): LineAnswer? {
    val match =
        when (this) {
            ProductMatch.NotFood -> return LineAnswer.NotFood
            is ProductMatch.Food -> this
        }
    val food = match.food
    val size = match.pieceQuantity ?: match.packageQuantity
    fun public(database: String, id: String) =
        food.name.onReceipts.readable(MAX_FOOD_TEXT)?.let {
            LineAnswer.Public(
                database,
                id,
                it,
                brands = food.brand?.readable(MAX_FOOD_TEXT),
                packSize = size?.text,
            )
        }
    return when (val id = food.id) {
        is FoodSnapshotId.OpenFoodFacts -> public(OPEN_FOOD_FACTS, id.barcode)
        is FoodSnapshotId.SwissFoodComposition -> public(SWISS_DATABASE, id.id.toString())
        is FoodSnapshotId.UserProduct,
        is FoodSnapshotId.UserRecipe,
        // The server does not have this database.
        is FoodSnapshotId.FoodDataCentral ->
            listedFoodOrNull(id, food.name, food.brand, size)?.let {
                LineAnswer.Listed(FoodSnapshotIdConverter().fromId(it.id), it.name)
            }
        is FoodSnapshotId.Anonymous -> null
    }
}

/** With the brand and pack size, as far as known. Null without a name that can be read. */
fun listedFoodOrNull(
    id: FoodSnapshotId.Tracked,
    name: FoodName,
    brand: String?,
    packSize: AbsoluteQuantity?,
): ListedFood? {
    val nameAndBrand = if (brand.isNullOrBlank()) name.onReceipts else "${name.onReceipts} ($brand)"
    return listOfNotNull(nameAndBrand, packSize?.text).joinToString().readable(MAX_FOOD_TEXT)?.let {
        ListedFood(id, it, plainName = name.onReceipts)
    }
}

private fun MeasuredFoodSnapshot.toListedFoodOrNull(): ListedFood? =
    (id.food as? FoodSnapshotId.Tracked)?.let {
        listedFoodOrNull(it, name, snapshot.brand, quantity.packageQuantity)
    }

/** The shops are Polish. */
private val FoodName.onReceipts: String
    get() = polish ?: fallback

/** Such as "400 g" instead of "400.0 g". */
private val AbsoluteQuantity.text: String
    get() =
        when (this) {
            is AbsoluteQuantity.Weight -> weight.toString()
            is AbsoluteQuantity.Volume -> volume.toString()
        }.replace(".0 ", " ")

/** A food in a stash or in the diary, and since when. */
data class UsedFood(val food: MeasuredFoodSnapshot, val at: Instant)

/**
 * What the photo server can suggest: all [own] products and then the other foods, each once and
 * those last used first. Too many of them are left out from the end.
 *
 * @param recipes those that were not deleted, which the diary does not know.
 * @param favorites come last, because nobody knows when they were used.
 */
fun foodsToSuggest(
    own: List<ListedFood>,
    recipes: Set<FoodSnapshotId.UserRecipe>,
    used: List<UsedFood>,
    favorites: List<MeasuredFoodSnapshot>,
): List<ListedFood> {
    val lastUsed =
        used
            .sortedByDescending { it.at }
            .mapNotNull { it.food.toListedFoodOrNull() }
            .filter { (id) ->
                when (id) {
                    is FoodSnapshotId.UserProduct -> own.any { it.id == id }
                    is FoodSnapshotId.UserRecipe -> id in recipes
                    else -> true
                }
            }
            .distinctBy { it.id }
    val ranks = lastUsed.withIndex().associate { (rank, it) -> it.id to rank }
    return (own.sortedBy { ranks[it.id] ?: Int.MAX_VALUE } +
            lastUsed +
            favorites.mapNotNull { it.toListedFoodOrNull() })
        .distinctBy { it.id }
        .take(MAX_FOODS)
}
