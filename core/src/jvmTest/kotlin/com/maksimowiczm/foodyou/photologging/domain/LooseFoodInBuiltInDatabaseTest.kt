package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

class LooseFoodInBuiltInDatabaseTest {
    /** The English names the built-in food database is made from. */
    private val foods =
        Json.decodeFromString<Map<String, String>>(
                File("../swiss-food-composition/data/i18n/en.json").readText()
            )
            .map { (id, name) ->
                LooseFood(
                    FoodSnapshotId.SwissFoodComposition(id.toLong()),
                    FoodName(english = name, fallback = name),
                )
            }

    @Test
    fun matching_commonLooseFood_selectsItRaw() {
        val expected =
            mapOf(
                "tomato" to "Tomato, raw",
                "apple" to "Apple, fresh",
                "banana" to "Banana, raw",
                "carrot" to "Carrot, raw",
                "egg" to "Egg, raw",
                "strawberries" to "Strawberry, fresh",
                "potato" to "Potato, peeled, raw",
                "onion" to "Onion, raw",
                "mandarin" to "Mandarin, fresh",
                "cucumber" to "Cucumber, raw",
                "kiwi" to "Kiwi fruit, raw",
                "red bell pepper" to "Bell pepper, red, raw",
                "lime" to null,
                "lettuce" to null,
            )

        assertEquals(
            expected,
            expected.mapValues { (name, _) -> foods.matching(name).firstOrNull()?.name?.english },
        )
    }
}
