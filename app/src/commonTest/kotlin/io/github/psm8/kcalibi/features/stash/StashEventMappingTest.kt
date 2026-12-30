package io.github.psm8.kcalibi.features.stash

import com.maksimowiczm.foodyou.app.infrastructure.room.DomainEventMapper
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import io.github.psm8.kcalibi.stash.domain.BatchAddedEvent
import io.github.psm8.kcalibi.stash.domain.BatchAmount
import io.github.psm8.kcalibi.stash.domain.BatchAmountCorrectedEvent
import io.github.psm8.kcalibi.stash.domain.BatchAmountTakenEvent
import io.github.psm8.kcalibi.stash.domain.BatchArchivedEvent
import io.github.psm8.kcalibi.stash.domain.BatchFoodChangedEvent
import io.github.psm8.kcalibi.stash.domain.BatchId
import io.github.psm8.kcalibi.stash.domain.BatchMovedEvent
import io.github.psm8.kcalibi.stash.domain.BatchRemovedEvent
import io.github.psm8.kcalibi.stash.domain.StashCorrectionReason
import io.github.psm8.kcalibi.stash.domain.StashCreatedEvent
import io.github.psm8.kcalibi.stash.domain.StashDeletedEvent
import io.github.psm8.kcalibi.stash.domain.StashId
import io.github.psm8.kcalibi.stash.domain.StashPriorityChangedEvent
import io.github.psm8.kcalibi.stash.domain.StashRenamedEvent
import io.github.psm8.kcalibi.stash.domain.StashSource
import io.github.psm8.kcalibi.stash.domain.StashSourceChosenEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Stored names can never change, so they are spelled out here. */
class StashEventMappingTest {
    private val stashId = StashId(Uuid.parse("11111111-1111-1111-1111-111111111111"))
    private val batchId = BatchId(Uuid.parse("22222222-2222-2222-2222-222222222222"))

    @Test
    fun stashCreated_keepsStoredFormat() {
        assertStoredAs(
            StashCreatedEvent(stashId, "Home"),
            """
                {
                    "type": "kcalibi.stash-created",
                    "stashId": {"value": "11111111-1111-1111-1111-111111111111"},
                    "name": "Home"
                }
                """,
        )
    }

    @Test
    fun batchAdded_keepsStoredFormat() {
        val event =
            BatchAddedEvent(
                batchId = batchId,
                stashId = stashId,
                snapshot =
                    MeasuredFoodSnapshot(
                        snapshot =
                            TrackedLeafFoodSnapshot(
                                id = FoodSnapshotId.OpenFoodFacts("123"),
                                name = FoodName(fallback = "Bread"),
                                brand = null,
                                image = null,
                                nutritionFacts = NutritionFacts(),
                            ),
                        quantity =
                            FoodSnapshotQuantity.Package(
                                packages = 2.0,
                                servingQuantity = null,
                                packageQuantity = 500.grams.toAbsoluteQuantity(),
                            ),
                    ),
                addedAt = Instant.parse("2026-01-10T12:00:00Z"),
            )

        assertStoredAs(
            event,
            """
                {
                    "type": "kcalibi.batch-added",
                    "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                    "stashId": {"value": "11111111-1111-1111-1111-111111111111"},
                    "snapshot": {
                        "snapshot": {
                            "type": "com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot",
                            "id": {
                                "type": "com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId.OpenFoodFacts",
                                "barcode": "123"
                            },
                            "name": {"fallback": "Bread"},
                            "nutritionFacts": {}
                        },
                        "quantity": {
                            "type": "com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity.Package",
                            "packages": 2.0,
                            "packageQuantity": {
                                "type": "com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity.Weight",
                                "weight": {"grams": 500.0, "unit": "Grams"}
                            }
                        }
                    },
                    "addedAt": {"epochSeconds": 1768046400}
                }
                """,
        )
    }

    @Test
    fun batchAmountTaken_keepsStoredFormat() {
        val event =
            BatchAmountTakenEvent(
                batchId = batchId,
                diaryEntryId = FoodDiaryEntryId(Uuid.parse("33333333-3333-3333-3333-333333333333")),
                amount = BatchAmount(packages = 0.5, servings = 2.0, grams = 30.0),
                entryTimestamp = Instant.parse("2026-01-10T12:00:00Z"),
            )

        assertStoredAs(
            event,
            """
                {
                    "type": "kcalibi.batch-amount-taken",
                    "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                    "diaryEntryId": {"id": "33333333-3333-3333-3333-333333333333"},
                    "amount": {"packages": 0.5, "servings": 2.0, "grams": 30.0},
                    "entryTimestamp": {"epochSeconds": 1768046400}
                }
                """,
        )
    }

    @Test
    fun batchAmountCorrected_keepsStoredFormat() {
        val event =
            BatchAmountCorrectedEvent(
                batchId = batchId,
                amountLeft = BatchAmount(packages = 0.5),
                reason = StashCorrectionReason.ThrownAway,
            )

        assertStoredAs(
            event,
            """
                {
                    "type": "kcalibi.batch-amount-corrected",
                    "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                    "amountLeft": {"packages": 0.5},
                    "reason": "ThrownAway"
                }
                """,
        )
        val nothingLeft = event.copy(amountLeft = BatchAmount())
        assertEquals(JsonObject(emptyMap()), stored(nothingLeft)["amountLeft"])
        assertEquals(nothingLeft, DomainEventMapper.toDomainEvent(entity(nothingLeft)))
        assertEquals("WrongCount", StashCorrectionReason.WrongCount.name)
        assertEquals("UsedInDish", StashCorrectionReason.UsedInDish.name)
        val raised = event.copy(reason = null)
        assertEquals(JsonObject(stored(event) - "reason"), stored(raised))
        assertEquals(raised, DomainEventMapper.toDomainEvent(entity(raised)))
    }

    @Test
    fun stashSourceChosen_fromBatch_keepsStoredFormat() {
        val event =
            StashSourceChosenEvent(FoodDiaryEntryId(), StashSource.FromBatch(batchId), emptySet())

        assertEquals(
            Json.parseToJsonElement(
                """
                {
                    "type": "from-batch",
                    "batchId": {"value": "22222222-2222-2222-2222-222222222222"}
                }
                """
            ),
            stored(event)["source"],
        )
        assertEquals(event, DomainEventMapper.toDomainEvent(entity(event)))
    }

    @Test
    fun batchArchived_keepsStoredFormat() {
        assertStoredAs(
            BatchArchivedEvent(batchId),
            """
                {
                    "type": "kcalibi.batch-archived",
                    "batchId": {"value": "22222222-2222-2222-2222-222222222222"}
                }
                """,
        )
    }

    @Test
    fun stashRenamed_keepsStoredFormat() =
        assertStoredAs(
            StashRenamedEvent(stashId, "Flat"),
            """
            {
                "type": "kcalibi.stash-renamed",
                "stashId": {"value": "11111111-1111-1111-1111-111111111111"},
                "name": "Flat"
            }
            """,
        )

    @Test
    fun stashPriorityChanged_keepsStoredFormat() =
        assertStoredAs(
            StashPriorityChangedEvent(listOf(stashId)),
            """
            {
                "type": "kcalibi.stash-priority-changed",
                "stashIds": [{"value": "11111111-1111-1111-1111-111111111111"}]
            }
            """,
        )

    @Test
    fun stashDeleted_keepsStoredFormat() =
        assertStoredAs(
            StashDeletedEvent(stashId),
            """
            {
                "type": "kcalibi.stash-deleted",
                "stashId": {"value": "11111111-1111-1111-1111-111111111111"}
            }
            """,
        )

    @Test
    fun batchMoved_keepsStoredFormat() =
        assertStoredAs(
            BatchMovedEvent(batchId, stashId),
            """
            {
                "type": "kcalibi.batch-moved",
                "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                "stashId": {"value": "11111111-1111-1111-1111-111111111111"}
            }
            """,
        )

    @Test
    fun batchFoodChanged_keepsStoredFormat() =
        assertStoredAs(
            BatchFoodChangedEvent(
                batchId = batchId,
                snapshot =
                    MeasuredFoodSnapshot(
                        snapshot =
                            TrackedLeafFoodSnapshot(
                                id = FoodSnapshotId.OpenFoodFacts("123"),
                                name = FoodName(fallback = "Bread"),
                                brand = null,
                                image = null,
                                nutritionFacts = NutritionFacts(),
                            ),
                        quantity = FoodSnapshotQuantity.Weight(400.grams, null, null),
                    ),
            ),
            """
            {
                "type": "kcalibi.batch-food-changed",
                "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                "snapshot": {
                    "snapshot": {
                        "type": "com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot",
                        "id": {
                            "type": "com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId.OpenFoodFacts",
                            "barcode": "123"
                        },
                        "name": {"fallback": "Bread"},
                        "nutritionFacts": {}
                    },
                    "quantity": {
                        "type": "com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity.Weight",
                        "absoluteWeight": {"grams": 400.0, "unit": "Grams"}
                    }
                }
            }
            """,
        )

    @Test
    fun batchRemoved_keepsStoredFormat() =
        assertStoredAs(
            BatchRemovedEvent(batchId),
            """
            {
                "type": "kcalibi.batch-removed",
                "batchId": {"value": "22222222-2222-2222-2222-222222222222"}
            }
            """,
        )

    private fun assertStoredAs(event: DomainEvent, json: String) {
        assertEquals(Json.parseToJsonElement(json), stored(event))
        assertEquals(event, DomainEventMapper.toDomainEvent(entity(event)))
    }

    @Test
    fun stashSourceChosen_keepsStoredFormat() {
        val event =
            StashSourceChosenEvent(
                diaryEntryId = FoodDiaryEntryId(Uuid.parse("33333333-3333-3333-3333-333333333333")),
                source = StashSource.FromStash(stashId),
                releasedBatchIds = setOf(batchId),
            )

        assertStoredAs(
            event,
            """
                {
                    "type": "kcalibi.stash-source-chosen",
                    "diaryEntryId": {"id": "33333333-3333-3333-3333-333333333333"},
                    "source": {
                        "type": "from-stash",
                        "stashId": {"value": "11111111-1111-1111-1111-111111111111"}
                    },
                    "releasedBatchIds": [{"value": "22222222-2222-2222-2222-222222222222"}]
                }
                """,
        )
    }

    @Test
    fun stashSourceChosen_notFromStash_keepsStoredFormat() {
        val event = StashSourceChosenEvent(FoodDiaryEntryId(), StashSource.NotFromStash, emptySet())

        assertEquals(
            Json.parseToJsonElement(
                """
                {"type": "not-from-stash"}
                """
            ),
            stored(event)["source"],
        )
        assertEquals(event, DomainEventMapper.toDomainEvent(entity(event)))
    }

    @Test
    fun stashSourceChosen_automatic_keepsStoredFormat() {
        val event = StashSourceChosenEvent(FoodDiaryEntryId(), StashSource.Automatic, emptySet())

        assertEquals(
            Json.parseToJsonElement(
                """
                {"type": "automatic"}
                """
            ),
            stored(event)["source"],
        )
        assertEquals(event, DomainEventMapper.toDomainEvent(entity(event)))
    }

    private fun stored(event: DomainEvent): JsonObject =
        Json.parseToJsonElement(entity(event).payloadJson).jsonObject

    private fun entity(event: DomainEvent) =
        DomainEventMapper.toRoomStoredEventEntity(
            event = event,
            stream = "stream",
            dbId = Uuid.random(),
            persistedAtTimestamp = Instant.fromEpochMilliseconds(0),
        )
}
