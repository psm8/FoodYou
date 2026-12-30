package com.maksimowiczm.foodyou.app.infrastructure.room

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.domain.BatchId
import io.github.psm8.kcalibi.assumedeating.ChosenPlan
import io.github.psm8.kcalibi.assumedeating.ChosenPlanForgottenEvent
import io.github.psm8.kcalibi.assumedeating.ChosenPlanRememberedEvent
import io.github.psm8.kcalibi.assumedeating.OtherFoodMealChosenEvent
import io.github.psm8.kcalibi.assumedeating.ScalePhotoSavedEvent
import io.github.psm8.kcalibi.assumedeating.SettledDaysLoggedEvent
import io.github.psm8.kcalibi.assumedeating.Skip
import io.github.psm8.kcalibi.assumedeating.SkipAddedEvent
import io.github.psm8.kcalibi.assumedeating.SkipUndoneEvent
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import io.github.psm8.kcalibi.assumedeating.UsePlanRestartedEvent
import io.github.psm8.kcalibi.assumedeating.UsePlanSetEvent
import io.github.psm8.kcalibi.assumedeating.UsedInDishEvent
import io.github.psm8.kcalibi.dailygoal.DailyGoalRemovedEvent
import io.github.psm8.kcalibi.dailygoal.DailyGoalSetEvent
import io.github.psm8.kcalibi.packaging.PackagingWeightRemovedEvent
import io.github.psm8.kcalibi.packaging.PackagingWeightSetEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.Json

/** Stored names can never change, so they are spelled out here. */
class AssumedEatingEventMappingTest {
    private val batchId = BatchId(Uuid.parse("22222222-2222-2222-2222-222222222222"))
    private val meal = MealId(Uuid.parse("33333333-3333-3333-3333-333333333333"))
    private val start = LocalDateTime(2026, 1, 10, 17, 0)
    private val rice = FoodSnapshotId.OpenFoodFacts("123")

    @Test
    fun usePlanSet_keepsStoredFormat() {
        assertStored(
            """
            {
                "type": "kcalibi.use-plan-set",
                "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                "start": "2026-01-10T17:00",
                "lastDay": "2026-04-09",
                "suitedMeals": [{"value": "33333333-3333-3333-3333-333333333333"}],
                "isDayOfPurchase": true
            }
            """,
            UsePlanSetEvent(batchId, start, LocalDate(2026, 4, 9), setOf(meal), true),
        )
        assertStored(
            """
            {
                "type": "kcalibi.use-plan-set",
                "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                "start": "2026-01-10T17:00",
                "suitedMeals": [],
                "isDayOfPurchase": false
            }
            """,
            UsePlanSetEvent(batchId, start, lastDay = null, emptySet(), false),
        )
    }

    @Test
    fun usePlanRestarted_keepsStoredFormat() {
        assertStored(
            """
            {
                "type": "kcalibi.use-plan-restarted",
                "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                "start": "2026-01-10T17:00",
                "loggedMeals": [{"value": "33333333-3333-3333-3333-333333333333"}]
            }
            """,
            UsePlanRestartedEvent(batchId, start, setOf(meal)),
        )
    }

    @Test
    fun usedInDish_keepsStoredFormat() {
        assertStored(
            """
            {
                "type": "kcalibi.used-in-dish",
                "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                "at": "2026-01-10T17:00",
                "grams": 500.0
            }
            """,
            UsedInDishEvent(batchId, start, grams = 500.0),
        )
    }

    @Test
    fun settledDaysLogged_keepsStoredFormat() {
        assertStored(
            """
            {
                "type": "kcalibi.settled-days-logged",
                "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                "before": "2026-01-10"
            }
            """,
            SettledDaysLoggedEvent(batchId, before = LocalDate(2026, 1, 10)),
        )
    }

    @Test
    fun chosenPlanRemembered_keepsStoredFormat() {
        mapOf(
                """{"type": "one-meal"}""" to UsePeriod.OneMeal,
                """{"type": "days", "count": 45}""" to UsePeriod.Days(45),
                """{"type": "months", "count": 3}""" to UsePeriod.Months(3),
            )
            .forEach { (json, period) ->
                assertStored(
                    """
                    {
                        "type": "kcalibi.chosen-plan-remembered",
                        "food": $STORED_RICE,
                        "choice": {
                            "period": $json,
                            "suitedMeals": [{"value": "33333333-3333-3333-3333-333333333333"}]
                        }
                    }
                    """,
                    ChosenPlanRememberedEvent(rice, ChosenPlan(period, setOf(meal))),
                )
            }
    }

    @Test
    fun chosenPlanWithoutAPeriodOrMeals_leavesThemOut() {
        assertStored(
            """{"type": "kcalibi.chosen-plan-remembered", "food": $STORED_RICE, "choice": {}}""",
            ChosenPlanRememberedEvent(rice, ChosenPlan()),
        )
    }

    @Test
    fun chosenPlanForgotten_keepsStoredFormat() {
        assertStored(
            """{"type": "kcalibi.chosen-plan-forgotten", "food": $STORED_RICE}""",
            ChosenPlanForgottenEvent(rice),
        )
    }

    @Test
    fun otherFoodMealChosen_keepsStoredFormat() {
        assertStored(
            """
            {
                "type": "kcalibi.other-food-meal-chosen",
                "mealId": {"value": "33333333-3333-3333-3333-333333333333"}
            }
            """,
            OtherFoodMealChosenEvent(meal),
        )
        assertStored(
            """{"type": "kcalibi.other-food-meal-chosen"}""",
            OtherFoodMealChosenEvent(null),
        )
    }

    @Test
    fun skipAddedAndUndone_keepStoredFormat() {
        val skip = Skip(LocalDate(2026, 1, 10), meal)
        mapOf(
                "kcalibi.skip-added" to SkipAddedEvent(batchId, skip),
                "kcalibi.skip-undone" to SkipUndoneEvent(batchId, skip),
            )
            .forEach { (name, event) ->
                assertStored(
                    """
                    {
                        "type": "$name",
                        "batchId": {"value": "22222222-2222-2222-2222-222222222222"},
                        "skip": {
                            "date": "2026-01-10",
                            "mealId": {"value": "33333333-3333-3333-3333-333333333333"}
                        }
                    }
                    """,
                    event,
                )
            }
    }

    @Test
    fun scalePhotoSaved_keepsStoredFormat() {
        assertStored(
            """
            {
                "type": "kcalibi.scale-photo-saved",
                "id": {"id": "44444444-4444-4444-4444-444444444444"}
            }
            """,
            ScalePhotoSavedEvent(
                FoodDiaryEntryId(Uuid.parse("44444444-4444-4444-4444-444444444444"))
            ),
        )
    }

    @Test
    fun dailyGoalSetAndRemoved_keepStoredFormat() {
        assertStored(
            """
            {
                "type": "kcalibi.daily-goal-set",
                "from": "2026-01-10",
                "kilocalories": 2000.0
            }
            """,
            DailyGoalSetEvent(LocalDate(2026, 1, 10), kilocalories = 2000.0),
        )
        assertStored(
            """{"type": "kcalibi.daily-goal-removed", "from": "2026-01-10"}""",
            DailyGoalRemovedEvent(LocalDate(2026, 1, 10)),
        )
    }

    @Test
    fun packagingWeightSetAndRemoved_keepStoredFormat() {
        assertStored(
            """{"type": "kcalibi.packaging-weight-set", "food": $STORED_RICE, "grams": 12.5}""",
            PackagingWeightSetEvent(rice, grams = 12.5),
        )
        assertStored(
            """{"type": "kcalibi.packaging-weight-removed", "food": $STORED_RICE}""",
            PackagingWeightRemovedEvent(rice),
        )
    }

    private fun assertStored(json: String, event: DomainEvent) {
        val entity =
            DomainEventMapper.toRoomStoredEventEntity(
                event,
                "Stream",
                Uuid.random(),
                Clock.System.now(),
            )

        assertEquals(Json.parseToJsonElement(json), Json.parseToJsonElement(entity.payloadJson))
        assertEquals(event, DomainEventMapper.toDomainEvent(entity))
    }

    private companion object {
        /** Food types of the original app are stored under their class names. */
        const val STORED_RICE =
            """{
                "type": "com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId.OpenFoodFacts",
                "barcode": "123"
            }"""
    }
}
