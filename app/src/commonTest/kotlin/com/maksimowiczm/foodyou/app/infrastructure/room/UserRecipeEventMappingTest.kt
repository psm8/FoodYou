package com.maksimowiczm.foodyou.app.infrastructure.room

import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipe
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeCreatedEvent
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json

/** Stored events can never be renamed, so the stored names are spelled out here. */
class UserRecipeEventMappingTest {
    private val recipe =
        UserRecipe(
            id = UserRecipeId(Uuid.parse("11111111-1111-1111-1111-111111111111")),
            name = FoodName(fallback = "Rice"),
            note = null,
            image = null,
            servings = 4.0,
            components = emptyList(),
        )

    @Test
    fun recipeStoredWithoutReadyWeight_loads() {
        val stored =
            """
            {
                "type": "com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeCreatedEvent",
                "recipe": {
                    "id": {"value": "11111111-1111-1111-1111-111111111111"},
                    "name": {"fallback": "Rice"},
                    "servings": 4.0,
                    "components": []
                }
            }
            """

        assertEquals(
            UserRecipeCreatedEvent(recipe),
            DomainEventMapper.toDomainEvent(
                entity(UserRecipeCreatedEvent(recipe)).copy(payloadJson = stored)
            ),
        )
    }

    @Test
    fun recipeWithReadyWeight_keepsStoredFormat() {
        val event = UserRecipeCreatedEvent(recipe.copy(readyWeight = 1200.grams))
        val entity = entity(event)

        assertEquals(
            Json.parseToJsonElement(
                """
                {
                    "type": "com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeCreatedEvent",
                    "recipe": {
                        "id": {"value": "11111111-1111-1111-1111-111111111111"},
                        "name": {"fallback": "Rice"},
                        "servings": 4.0,
                        "components": [],
                        "readyWeight": {"grams": 1200.0, "unit": "Grams"}
                    }
                }
                """
            ),
            Json.parseToJsonElement(entity.payloadJson),
        )
        assertEquals(event, DomainEventMapper.toDomainEvent(entity))
    }

    private fun entity(event: UserRecipeCreatedEvent) =
        DomainEventMapper.toRoomStoredEventEntity(
            event = event,
            stream = "stream",
            dbId = Uuid.random(),
            persistedAtTimestamp = Instant.fromEpochMilliseconds(0),
        )
}
