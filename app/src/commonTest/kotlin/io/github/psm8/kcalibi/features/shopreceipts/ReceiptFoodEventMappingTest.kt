package io.github.psm8.kcalibi.features.shopreceipts

import com.maksimowiczm.foodyou.app.infrastructure.room.DomainEventMapper
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import io.github.psm8.kcalibi.receiptmatching.NameSuggestion
import io.github.psm8.kcalibi.shopreceipts.Barcode
import io.github.psm8.kcalibi.shopreceipts.DecidedLine
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import io.github.psm8.kcalibi.shopreceipts.NamesSuggestedEvent
import io.github.psm8.kcalibi.shopreceipts.ProductMatch
import io.github.psm8.kcalibi.shopreceipts.ProductMatchedEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptFoodEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineCorrectedEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineId
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineMineEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineNotMineEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptLinesConfirmedEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptLinesDecidedEvent
import io.github.psm8.kcalibi.shopreceipts.Shop
import io.github.psm8.kcalibi.shopreceipts.ShopProduct
import io.github.psm8.kcalibi.shopreceipts.SuggestedName
import io.github.psm8.kcalibi.stash.domain.BatchId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json

/** Stored names can never change, so they are spelled out here. */
class ReceiptFoodEventMappingTest {
    private val json = Json { explicitNulls = false }
    private val receiptId = ReceiptId(Shop.Biedronka, "7")
    private val line = ReceiptLineId(receiptId, 3)
    private val lineJson = """{"receiptId": {"shop": "biedronka", "number": "7"}, "number": 3}"""
    private val batchId = BatchId(Uuid.parse("22222222-2222-2222-2222-222222222222"))
    private val snapshot =
        TrackedLeafFoodSnapshot(
            id = FoodSnapshotId.OpenFoodFacts("5900000000001"),
            name = FoodName(fallback = "Yoghurt"),
            brand = null,
            image = null,
            nutritionFacts = NutritionFacts(),
        )
    private val found = ProductMatch.Food(snapshot, null, null)
    private val food =
        MeasuredFoodSnapshot(snapshot, FoodSnapshotQuantity.Weight(400.grams, null, null))

    // The food itself is stored as in the stash, whose tests cover it.
    private val snapshotJson = json.encodeToString<FoodSnapshot>(snapshot)
    private val foodJson = json.encodeToString(food)

    @Test
    fun linesDecided_keepStoredFormat() {
        fun decided(number: Int, outcome: LineOutcome.Decided) =
            DecidedLine(number, ShopProduct.Public(Barcode("590000000000$number")), outcome)
        fun json(number: Int, outcome: String) =
            """{"number": $number,
                "product": {"type": "barcode", "barcode": "590000000000$number"},
                "outcome": {$outcome}}"""

        assertStored(
            """
            {
                "type": "kcalibi.receipt-lines-decided",
                "receiptId": {"shop": "biedronka", "number": "7"},
                "lines": [
                    ${json(0, """"type": "added", "batchId": {"value": "${batchId.value}"},
                        "food": $foodJson""",)},
                    ${json(1, """"type": "not-mine", "food": $foodJson""")},
                    ${json(2, """"type": "no-food"""")},
                    ${json(3, """"type": "no-calories", "found": {"food": $snapshotJson}""")},
                    ${json(4, """"type": "no-pack-size", "found": {"food": $snapshotJson}""")},
                    ${json(5, """"type": "not-food"""")},
                    ${json(6, """"type": "no-public-barcode"""")},
                    ${json(7, """"type": "unconfirmed", "food": $foodJson""")}
                ],
                "decidedAt": {"epochSeconds": 1768068000}
            }
            """,
            ReceiptLinesDecidedEvent(
                receiptId,
                listOf(
                    decided(0, LineOutcome.Added(batchId, food)),
                    decided(1, LineOutcome.NotMine(food)),
                    decided(2, LineOutcome.NoFood),
                    decided(3, LineOutcome.NoCalories(found)),
                    decided(4, LineOutcome.NoPackSize(found)),
                    decided(5, LineOutcome.NotFood),
                    decided(6, LineOutcome.NoPublicBarcode),
                    decided(7, LineOutcome.Unconfirmed(food)),
                ),
                Instant.parse("2026-01-10T18:00:00Z"),
            ),
        )
    }

    @Test
    fun linesConfirmed_keepStoredFormat() =
        assertStored(
            """
            {
                "type": "kcalibi.receipt-lines-confirmed",
                "receiptId": {"shop": "biedronka", "number": "7"},
                "lines": [
                    {"number": 3,
                        "product": {"type": "barcode", "barcode": "5900000000001"},
                        "outcome": {"type": "not-mine", "food": $foodJson}}
                ],
                "confirmedAt": {"epochSeconds": 1768068000}
            }
            """,
            ReceiptLinesConfirmedEvent(
                receiptId,
                listOf(
                    DecidedLine(
                        3,
                        ShopProduct.Public(Barcode("5900000000001")),
                        LineOutcome.NotMine(food),
                    )
                ),
                Instant.parse("2026-01-10T18:00:00Z"),
            ),
        )

    @Test
    fun productMatched_keepsStoredFormat() {
        val grams = 500.grams.toAbsoluteQuantity()
        val gramsJson = json.encodeToString<AbsoluteQuantity>(grams)

        assertStored(
            """{"type": "kcalibi.product-matched",
                "product": {"type": "shop-number", "shop": "biedronka", "number": "1234567"},
                "match": {"type": "food", "food": $snapshotJson, "servingQuantity": $gramsJson,
                    "packageQuantity": $gramsJson, "pieceQuantity": $gramsJson,
                    "isByBarcode": true},
                "line": $lineJson, "matchedAt": {"epochSeconds": 1768068000}}""",
            ProductMatchedEvent(
                ShopProduct.Numbered(Shop.Biedronka, "1234567"),
                ProductMatch.Food(snapshot, grams, grams, grams, isByBarcode = true),
                line,
                Instant.parse("2026-01-10T18:00:00Z"),
            ),
        )
        assertStored(
            """{"type": "kcalibi.product-matched",
                "product": {"type": "printed-name", "shop": "biedronka", "name": "Yoghurt"},
                "match": {"type": "not-food"},
                "line": $lineJson, "matchedAt": {"epochSeconds": 1768068000}}""",
            ProductMatchedEvent(
                ShopProduct.Named(Shop.Biedronka, "Yoghurt"),
                ProductMatch.NotFood,
                line,
                Instant.parse("2026-01-10T18:00:00Z"),
            ),
        )
    }

    /** Stored before matches were sent to the photo server. */
    @Test
    fun productMatched_withoutLineAndTime_isStillRead() {
        val product = ShopProduct.Named(Shop.Biedronka, "Yoghurt")
        val old =
            """{"type": "kcalibi.product-matched",
                "product": {"type": "printed-name", "shop": "biedronka", "name": "Yoghurt"},
                "match": {"type": "not-food"}}"""
        val stored = entity(NamesSuggestedEvent(emptyList())).copy(payloadJson = old)

        val event = DomainEventMapper.toDomainEvent(stored) as ProductMatchedEvent

        assertEquals(product to ProductMatch.NotFood, event.product to event.match)
    }

    @Test
    fun namesSuggested_keepStoredFormat() {
        fun product(name: String) = ShopProduct.Named(Shop.Biedronka, name)
        fun json(name: String, suggestion: String) =
            """{"product": {"type": "printed-name", "shop": "biedronka", "name": "$name"},
                "suggestion": {$suggestion}}"""
        // Stored like every other ID of a food.
        val idJson = json.encodeToString<FoodSnapshotId.Tracked>(snapshot.id)

        assertStored(
            """
            {
                "type": "kcalibi.names-suggested",
                "names": [
                    ${json("A", """"type": "food", "id": $idJson, "name": "Yoghurt",
                        "isUnsure": true""",)},
                    ${json("B", """"type": "name-only", "name": "Yoghurt", "isUnsure": false""")},
                    ${json("C", """"type": "not-food", "isUnsure": false""")}
                ]
            }
            """,
            NamesSuggestedEvent(
                listOf(
                    SuggestedName(
                        product("A"),
                        NameSuggestion.Food(snapshot.id, "Yoghurt", isUnsure = true),
                    ),
                    SuggestedName(product("B"), NameSuggestion.NameOnly("Yoghurt", false)),
                    SuggestedName(product("C"), NameSuggestion.NotFood(isUnsure = false)),
                )
            ),
        )
    }

    @Test
    fun lineCorrected_keepsStoredFormat() =
        assertStored(
            """{"type": "kcalibi.receipt-line-corrected", "line": $lineJson,
                "food": $foodJson}""",
            ReceiptLineCorrectedEvent(line, food),
        )

    @Test
    fun lineNotMineAndMine_keepStoredFormat() {
        assertStored(
            """{"type": "kcalibi.receipt-line-not-mine", "line": $lineJson, "left": $foodJson,
                "isAmountChanged": true}""",
            ReceiptLineNotMineEvent(line, food, isAmountChanged = true),
        )
        assertStored(
            """{"type": "kcalibi.receipt-line-not-mine", "line": $lineJson}""",
            ReceiptLineNotMineEvent(line, null),
        )
        assertStored(
            """{"type": "kcalibi.receipt-line-mine", "line": $lineJson,
                "added": {"batchId": {"value": "${batchId.value}"}, "food": $foodJson}}""",
            ReceiptLineMineEvent(line, LineOutcome.Added(batchId, food)),
        )
        assertStored(
            """{"type": "kcalibi.receipt-line-mine", "line": $lineJson}""",
            ReceiptLineMineEvent(line, null),
        )
    }

    private fun entity(event: ReceiptFoodEvent) =
        DomainEventMapper.toRoomStoredEventEntity(
            event = event,
            stream = "stream",
            dbId = Uuid.random(),
            persistedAtTimestamp = Instant.fromEpochMilliseconds(0),
        )

    private fun assertStored(json: String, event: ReceiptFoodEvent) {
        val entity = entity(event)
        assertEquals(Json.parseToJsonElement(json), Json.parseToJsonElement(entity.payloadJson))
        assertEquals(event, DomainEventMapper.toDomainEvent(entity))
        // Debug builds log every event.
        assertFalse("Yoghurt" in event.toString() || "5900000" in event.toString())
    }
}
