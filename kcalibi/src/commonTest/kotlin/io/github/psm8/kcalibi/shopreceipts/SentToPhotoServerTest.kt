package io.github.psm8.kcalibi.shopreceipts

import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters
import io.github.psm8.kcalibi.photologging.domain.ListedFood
import io.github.psm8.kcalibi.receiptmatching.LineAnswer
import io.github.psm8.kcalibi.receiptmatching.SentLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.datetime.LocalDate

/** All receipts and products here are made up. */
class SentToPhotoServerTest {
    private val date = LocalDate(2026, 1, 10)

    @Test
    fun line_hasThePriceOfOnePieceBeforeTheDiscount() {
        assertEquals(
            SentLine("biedronka", "Skyr", "5900000000001", null, 2.0, false, 2.5, date),
            line(barcode = "5900000000001", amount = 2.0, price = 500, discount = 100).sent(),
        )
    }

    @Test
    fun line_hasABarcodeOrANumberOfTheShop() {
        fun codes(code: String?) =
            line(barcode = code).sent()?.let { it.barcode to it.productNumber }

        assertEquals("0590000000002" to null, codes("590000000002"))
        assertEquals("59000001" to null, codes("59000001"))
        assertEquals(null to "2400000000001", codes("2400000000001"))
        assertEquals(null to "1234567", codes("1234567"))
        // For the server the zeros in front make no difference.
        assertEquals(null to "0240000000001", codes("0240000000001"))
        assertEquals(null to "0001234567", codes("0001234567"))
        assertEquals(null to "590000000000001", codes("590000000000001"))
        assertEquals(null to null, codes(null))
    }

    @Test
    fun line_hasOnlyCharactersThatCanBeSeenAndAtMost200() {
        fun name(name: String) = line(name = name).sent()?.name

        assertEquals("Skyr nat", name("\u200BSkyr\nnat\u0000"))
        // Cut in the middle of the emoji.
        assertEquals("x".repeat(199), name("x".repeat(199) + "\uD83C\uDF4E"))
        assertEquals("x".repeat(200), name("x".repeat(300)))
        assertNull(name(" \u200B\n"))
    }

    @Test
    fun line_thatTheServerWouldRefuse_isNotSent() {
        assertEquals(0.001, line(amount = 0.001, price = 1).sent()?.amount)
        assertNull(line(amount = 0.0004, price = 1).sent())
        assertNull(line(amount = 10_001.0, price = 100_000_000).sent())
        assertNull(line(price = 0).sent())
        assertNull(line(amount = 2.0, price = 1).sent())
        assertNull(line(price = 10_000_001).sent())
        assertNull(line().toSentLine(Shop.Biedronka, LocalDate(1999, 12, 31)))
    }

    @Test
    fun answer_saysWhichFoodItIs() {
        val id = Uuid.random()
        val pack = 400.grams.toAbsoluteQuantity()
        val piece = 62.5.grams.toAbsoluteQuantity()
        fun answer(id: FoodSnapshotId.Tracked, match: ProductMatch.Food.() -> ProductMatch.Food) =
            ProductMatch.Food(snapshot(id), null, null).match().toLineAnswer()

        assertEquals(
            LineAnswer.Listed("USER_PRODUCT:$id", "Jogurt (Made up), 400 g"),
            answer(FoodSnapshotId.UserProduct(id)) { copy(packageQuantity = pack) },
        )
        assertEquals(
            LineAnswer.Listed("FOOD_DATA_CENTRAL:7", "Jogurt (Made up)"),
            answer(FoodSnapshotId.FoodDataCentral(7)) { this },
        )
        assertEquals(
            LineAnswer.Public("open_food_facts", "590", "Jogurt", "Made up", "62.5 g"),
            answer(FoodSnapshotId.OpenFoodFacts("590")) {
                copy(packageQuantity = pack, pieceQuantity = piece)
            },
        )
        assertEquals(
            LineAnswer.Public("swiss", "7", "Jogurt", "Made up", null),
            answer(FoodSnapshotId.SwissFoodComposition(7)) { this },
        )
        val withoutBrand = snapshot(FoodSnapshotId.UserProduct(id)).copy(brand = " ")
        assertEquals(
            LineAnswer.Listed("USER_PRODUCT:$id", "Jogurt"),
            ProductMatch.Food(withoutBrand, null, null).toLineAnswer(),
        )
        assertEquals(LineAnswer.NotFood, ProductMatch.NotFood.toLineAnswer())
    }

    @Test
    fun foods_ownProductsComeFirst_eachOnceAndLastUsedFirst() {
        val (oldOwn, usedOwn) =
            List(2) { ListedFood(FoodSnapshotId.UserProduct(Uuid.random()), "Own") }
        fun listed(barcode: String) =
            ListedFood(public(barcode), "Jogurt (Made up), 330 ml", plainName = "Jogurt")

        val foods =
            foodsToSuggest(
                own = listOf(oldOwn, usedOwn),
                recipes = emptySet(),
                used =
                    listOf(
                        used(public("old"), day = 1),
                        used(usedOwn.id, day = 2),
                        used(public("new"), day = 3),
                        used(public("old"), day = 0),
                        used(
                            FoodSnapshotId.Anonymous(trackedId = public("copied")),
                            day = 1,
                            hour = 1,
                        ),
                        used(FoodSnapshotId.Anonymous(), day = 4),
                    ),
                favorites = listOf(measured(public("favorite")), measured(public("new"))),
            )

        assertEquals(
            listOf(
                usedOwn,
                oldOwn,
                listed("new"),
                listed("copied"),
                listed("old"),
                listed("favorite"),
            ),
            foods,
        )
    }

    /** The diary keeps them, and a copy in it knows which food it was. */
    @Test
    fun foods_deletedOnes_areLeftOut() {
        val recipe = FoodSnapshotId.UserRecipe(Uuid.random())
        val deleted =
            listOf(
                FoodSnapshotId.UserProduct(Uuid.random()),
                FoodSnapshotId.UserRecipe(Uuid.random()),
            )
        val used =
            (deleted + recipe).flatMap { listOf(it, FoodSnapshotId.Anonymous(trackedId = it)) }

        val foods =
            foodsToSuggest(
                own = emptyList(),
                recipes = setOf(recipe),
                used = used.map { used(it, day = 1) },
                favorites = emptyList(),
            )

        assertEquals(listOf<FoodSnapshotId>(recipe), foods.map { it.id })
    }

    @Test
    fun foods_moreThan1000_dropsTheOthersUsedLongestAgo() {
        val own = List(998) { ListedFood(FoodSnapshotId.UserProduct(Uuid.random()), "Own") }
        val used = (1..5).map { used(public("$it"), day = it) }

        val foods = foodsToSuggest(own, emptySet(), used, favorites = emptyList())

        assertEquals(own.map { it.id } + public("5") + public("4"), foods.map { it.id })
    }

    private fun public(barcode: String) = FoodSnapshotId.OpenFoodFacts(barcode)

    private fun used(id: FoodSnapshotId, day: Int, hour: Int = 0) =
        UsedFood(measured(id), Instant.parse("2026-01-01T00:00:00Z") + day.days + hour.hours)

    private fun measured(id: FoodSnapshotId) =
        MeasuredFoodSnapshot(
            when (id) {
                is FoodSnapshotId.Tracked -> snapshot(id)
                is FoodSnapshotId.Anonymous -> snapshot(public("any")).anonymize().copy(id = id)
            },
            FoodSnapshotQuantity.Package(1.0, null, 330.milliliters.toAbsoluteQuantity()),
        )

    private fun snapshot(id: FoodSnapshotId.Tracked) =
        TrackedLeafFoodSnapshot(
            id = id,
            name = FoodName(english = "Yoghurt", polish = "Jogurt", fallback = "Yoghurt"),
            brand = "Made up",
            image = null,
            nutritionFacts = NutritionFacts(),
        )

    private fun ReceiptLine.sent() = toSentLine(Shop.Biedronka, date)

    private fun line(
        name: String = "Skyr",
        barcode: String? = null,
        amount: Double = 1.0,
        price: Long = 500,
        discount: Long = 0,
    ) =
        ReceiptLine(
            number = 0,
            name = name,
            barcode = barcode?.let(::Barcode),
            amount = amount,
            isWeighed = false,
            price = Money(price),
            discount = Money(discount),
        )
}
