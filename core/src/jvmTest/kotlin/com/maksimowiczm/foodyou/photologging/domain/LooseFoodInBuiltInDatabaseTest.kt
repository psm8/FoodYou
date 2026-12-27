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
                LooseFoodMatch(
                    FoodSnapshotId.SwissFoodComposition(id.toLong()),
                    FoodName(english = name, fallback = name),
                )
            }

    private val expected =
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
            "orange" to "Orange, fresh",
            "kiwi" to "Kiwi fruit, raw",
            "red bell pepper" to "Bell pepper, red, raw",
            "cherry tomato" to "Tomato, raw",
            "red onion" to "Onion, raw",
            "green apple" to "Apple, fresh",
            "red grapes" to "Grape, green, fresh",
            "garlic clove" to "Garlic, raw",
            "salmon fillet" to "Salmon, cultured, raw",
            "button mushroom" to "Mushroom, raw",
            "chicken breast" to "Chicken, breast, with skin, raw",
            "pepper" to "Bell pepper, green, raw",
            "red pepper" to "Bell pepper, red, raw",
            "cabbage" to "Chinese cabbage, raw",
            "lettuce" to "Butterhead lettuce, raw",
            "peas" to "Green pea, raw",
            "rice" to "Rice parboiled, raw",
            "white rice" to "Rice parboiled, raw",
            "cooked rice" to "Rice parboiled, cooked in salted water (uniodised)",
            "steamed rice" to "Rice parboiled, cooked in salted water (uniodised)",
            "boiled egg" to "Chicken egg, whole, hard boiled",
            "baked potato" to "Potato, new, with skin, boiled (without salt)",
            "canned tomato" to "Tomato, peeled (pelati), canned",
            "pasta" to "Pasta with egg, cooked in salted water (uniodised)",
            "lentils" to "Lentil, split, cooked (without addition of fat and salt)",
            "chickpeas" to "Chickpea, cooked (without addition of fat and salt)",
            "tofu" to "Tofu, firm, plain (average)",
            "pumpkin" to "Pumpkin, raw",
            "yogurt" to "Yogurt natural",
            "greek yogurt" to "Yogurt natural",
            "oat milk" to "Milk (average)",
            "kidney beans" to "Bean, green, raw",
            "rice cake" to "Cake with carrots",
            "artichoke" to "Jerusalem artichoke, raw",
            "dried cranberries" to "Cranberry, fresh",
            "cooked millet" to "Millet, grain peeled",
            "canned chickpeas" to "Chickpea, dried",
            "roast beef" to
                "Beef, shoulder, medium roast in oven (without addition of fat and salt)",
            "lime" to null,
            "clove" to null,
            "egg noodles" to null,
            "butter lettuce" to null,
            "macadamia nut" to null,
            "courgette" to null,
        )

    @Test
    fun matching_commonLooseFood_selectsTheBestEntry() {
        assertEquals(
            expected,
            expected.mapValues { (name, _) -> foods.matching(name).firstOrNull()?.name?.english },
        )
    }

    @Test
    fun fitsRoughly_selectedEntry_onlyWhenItIsNotExactlyTheWantedFood() {
        assertEquals(
            setOf(
                "cherry tomato",
                "red onion",
                "green apple",
                "red grapes",
                "button mushroom",
                "pepper",
                "red pepper",
                "cabbage",
                "lettuce",
                "peas",
                "white rice",
                "steamed rice",
                "boiled egg",
                "baked potato",
                "greek yogurt",
                "oat milk",
                "kidney beans",
                "rice cake",
                "artichoke",
                "dried cranberries",
                "cooked millet",
                "canned chickpeas",
            ),
            expected.keys
                .filter { foods.matching(it).firstOrNull()?.fitsRoughly(it) == true }
                .toSet(),
        )
    }
}
