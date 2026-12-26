package com.maksimowiczm.foodyou.app.infrastructure.room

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
import com.maksimowiczm.foodyou.stash.domain.BatchAddedEvent
import com.maksimowiczm.foodyou.stash.domain.BatchAmountCorrectedEvent
import com.maksimowiczm.foodyou.stash.domain.BatchAmountTakenEvent
import com.maksimowiczm.foodyou.stash.domain.BatchArchivedEvent
import com.maksimowiczm.foodyou.stash.domain.BatchFoodChangedEvent
import com.maksimowiczm.foodyou.stash.domain.BatchId
import com.maksimowiczm.foodyou.stash.domain.BatchMovedEvent
import com.maksimowiczm.foodyou.stash.domain.BatchRemovedEvent
import com.maksimowiczm.foodyou.stash.domain.ResizedTakenFood
import com.maksimowiczm.foodyou.stash.domain.StashCorrectionReason
import com.maksimowiczm.foodyou.stash.domain.StashCreatedEvent
import com.maksimowiczm.foodyou.stash.domain.StashDeletedEvent
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashPriorityChangedEvent
import com.maksimowiczm.foodyou.stash.domain.StashRenamedEvent
import com.maksimowiczm.foodyou.stash.domain.StashSource
import com.maksimowiczm.foodyou.stash.domain.StashSourceChosenEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** Stored events can never be renamed, so the stored names are spelled out here. */
class StashEventMappingTest {
    private val stashId = StashId(Uuid.parse("11111111-1111-1111-1111-111111111111"))
    private val batchId = BatchId(Uuid.parse("22222222-2222-2222-2222-222222222222"))

    @Test
    fun stashCreated_keepsStoredFormat() {
        assertStoredAs(
            StashCreatedEvent(stashId, "Home"),
            """
                {
                    "type": "com.maksimowiczm.foodyou.stash.domain.StashCreatedEvent",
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
                    "type": "com.maksimowiczm.foodyou.stash.domain.BatchAddedEvent",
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
                amount = 200.grams,
                entryTimestamp = Instant.parse("2026-01-10T12:00:00Z"),
            )

        assertStoredAs(
            event,
            """
                {
                    "type": "com.maksimowiczm.foodyou.stash.domain.BatchAmountTakenEvent",
                    "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                    "diaryEntryId": {"id": "33333333-3333-3333-3333-333333333333"},
                    "amount": {"grams": 200.0, "unit": "Grams"},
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
                amountLeft =
                    FoodSnapshotQuantity.Package(
                        packages = 0.5,
                        servingQuantity = null,
                        packageQuantity = 500.grams.toAbsoluteQuantity(),
                    ),
                reason = StashCorrectionReason.ThrownAway,
            )

        assertStoredAs(
            event,
            """
                {
                    "type": "com.maksimowiczm.foodyou.stash.domain.BatchAmountCorrectedEvent",
                    "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                    "amountLeft": {
                        "type": "com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity.Package",
                        "packages": 0.5,
                        "packageQuantity": {
                            "type": "com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity.Weight",
                            "weight": {"grams": 500.0, "unit": "Grams"}
                        }
                    },
                    "reason": "ThrownAway"
                }
                """,
        )
        assertEquals("WrongCount", StashCorrectionReason.WrongCount.name)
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
                    "type": "com.maksimowiczm.foodyou.stash.domain.StashSource.FromBatch",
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
                    "type": "com.maksimowiczm.foodyou.stash.domain.BatchArchivedEvent",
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
                "type": "com.maksimowiczm.foodyou.stash.domain.StashRenamedEvent",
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
                "type": "com.maksimowiczm.foodyou.stash.domain.StashPriorityChangedEvent",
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
                "type": "com.maksimowiczm.foodyou.stash.domain.StashDeletedEvent",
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
                "type": "com.maksimowiczm.foodyou.stash.domain.BatchMovedEvent",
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
                resizedTaken =
                    listOf(
                        ResizedTakenFood(
                            FoodDiaryEntryId(Uuid.parse("33333333-3333-3333-3333-333333333333")),
                            factor = 0.8,
                        )
                    ),
            ),
            """
            {
                "type": "com.maksimowiczm.foodyou.stash.domain.BatchFoodChangedEvent",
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
                },
                "resizedTaken": [
                    {
                        "diaryEntryId": {"id": "33333333-3333-3333-3333-333333333333"},
                        "factor": 0.8
                    }
                ]
            }
            """,
        )

    @Test
    fun batchRemoved_keepsStoredFormat() =
        assertStoredAs(
            BatchRemovedEvent(batchId),
            """
            {
                "type": "com.maksimowiczm.foodyou.stash.domain.BatchRemovedEvent",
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
                    "type": "com.maksimowiczm.foodyou.stash.domain.StashSourceChosenEvent",
                    "diaryEntryId": {"id": "33333333-3333-3333-3333-333333333333"},
                    "source": {
                        "type": "com.maksimowiczm.foodyou.stash.domain.StashSource.FromStash",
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
                {"type": "com.maksimowiczm.foodyou.stash.domain.StashSource.NotFromStash"}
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
                {"type": "com.maksimowiczm.foodyou.stash.domain.StashSource.Automatic"}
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
