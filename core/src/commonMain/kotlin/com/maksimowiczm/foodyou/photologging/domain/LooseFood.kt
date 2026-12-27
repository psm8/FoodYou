package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId

/** A loose food found in a food database. */
data class LooseFood(val id: FoodSnapshotId.Tracked, val name: FoodName)

private const val MAX_MATCHES = 6

/**
 * The foods that are what the English [name] says, best match first: raw before processed, then the
 * shortest name.
 *
 * Food databases name the food first and describe it after a comma or in brackets, such as "Tomato,
 * dried, in oil". So "Tomato soup" is not a tomato, because "soup" is part of the food. Every word
 * of [name] has to be found, but the description can say more.
 */
fun List<LooseFood>.matching(name: String): List<LooseFood> {
    val wanted = name.words()
    return filter {
            val food = it.englishName.substringBefore(',').substringBefore('(').words()
            food.isNotEmpty() &&
                wanted.containsAll(food) &&
                it.englishName.words().containsAll(wanted)
        }
        .distinctBy { it.englishName }
        .sortedWith(
            compareByDescending<LooseFood> { it.isRaw }.thenBy { it.englishName.words().size }
        )
        .take(MAX_MATCHES)
}

private val LooseFood.englishName: String
    get() = name.english ?: name.fallback

private val LooseFood.isRaw: Boolean
    get() = englishName.words().any { it == "raw" || it == "fresh" }

private val wordRegex = Regex("""\p{L}+""")

/** The words in singular. "Fruit" is left out, because "Kiwi fruit" is a kiwi. */
private fun String.words(): List<String> =
    wordRegex.findAll(lowercase()).map { it.value.singular() }.filter { it != "fruit" }.toList()

private fun String.singular(): String =
    when {
        endsWith("ies") -> dropLast(3) + "y"
        listOf("oes", "ches", "shes").any(::endsWith) -> dropLast(2)
        endsWith("s") -> dropLast(1)
        else -> this
    }
