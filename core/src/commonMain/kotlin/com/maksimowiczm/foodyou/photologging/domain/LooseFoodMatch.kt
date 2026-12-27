package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId

/** An entry of a food database that fits a loose food. */
data class LooseFoodMatch(val id: FoodSnapshotId.Tracked, val name: FoodName)

private const val MAX_MATCHES = 6

/**
 * The entries that fit the English [name] of a loose food, best first.
 *
 * Databases name the food first and then describe it: "Tomato, dried, in oil". The last word of the
 * food says what it is, so "Tomato soup" is a soup and never fits a tomato. An entry fits when
 * - its food is wanted and nothing wanted is missing, or only details are ("cherry tomato" finds
 *   "Tomato, raw"), or
 * - its food is more precise by one word ("pepper" finds "Bell pepper, red, raw").
 *
 * The best entry misses the fewest wanted words. Then come the wanted state ("cooked rice"), or
 * else raw, plain, cooked and preserved in this order, the least precise food and the shortest
 * name.
 */
fun List<LooseFoodMatch>.matching(name: String): List<LooseFoodMatch> {
    val wanted = WantedFood(name)
    return map(::DatabaseEntry)
        .filter(wanted::fits)
        .distinctBy { it.name }
        .sortedWith(wanted.bestFirst)
        .take(MAX_MATCHES)
        .map { it.match }
}

/**
 * Whether this match is not exactly the food [name] says: the database has no such detail ("red
 * onion" finds "Onion, raw"), names another kind ("pepper" finds "Bell pepper, red, raw") or only
 * has another state ("dried cranberries" finds "Cranberry, fresh").
 */
fun LooseFoodMatch.fitsRoughly(name: String): Boolean =
    !WantedFood(name).isExactly(DatabaseEntry(this))

private class WantedFood(name: String) {
    private val words = name.words()
    private val food = words.filter { listOf(it).foodState() == FoodState.Plain }
    private val stateWords = words - food.toSet()
    private val state = if (stateWords.isEmpty()) null else stateWords.foodState()

    /** What the food is: "tomato" for a cherry tomato, "garlic" for a garlic clove. */
    private val mainWord = food.lastOrNull { it !in portionWords }

    fun fits(entry: DatabaseEntry): Boolean {
        if (mainWord == null || entry.food.isEmpty()) return false
        val nothingMissing = entry.words.containsAll(food)
        return when (extraWords(entry)) {
            0 -> nothingMissing || mainWord in entry.food
            1 -> nothingMissing && entry.food.last() == mainWord
            else -> false
        }
    }

    fun isExactly(entry: DatabaseEntry): Boolean =
        extraWords(entry) == 0 &&
            entry.words.containsAll(food - portionWords) &&
            !isInAnotherState(entry)

    val bestFirst: Comparator<DatabaseEntry> =
        compareBy<DatabaseEntry>(
            { entry -> food.count { it !in entry.words } },
            ::isInAnotherState,
            { it.state },
            { extraWords(it) },
            { entry -> stateWords.count { it !in entry.words } },
            { it.words.size },
            { it.name },
        )

    private fun isInAnotherState(entry: DatabaseEntry): Boolean =
        state != null && entry.state != state

    private fun extraWords(entry: DatabaseEntry): Int = entry.food.count { it !in food }
}

private class DatabaseEntry(val match: LooseFoodMatch) {
    val name = match.name.english ?: match.name.fallback
    val words = name.words()
    val state = words.foodState()

    /** The words that name the food, without the description: "rice" for "Rice polished, raw". */
    val food =
        name.split(descriptionStart, limit = 2).first().words().let { food ->
            food.take(1) +
                food.drop(1).dropLastWhile { it in rawWords || it.endsWith("ed") && it != "seed" }
        }
}

/** Best first when the user did not ask for one. */
private enum class FoodState {
    Raw,
    Plain,
    Cooked,
    Preserved,
}

private fun List<String>.foodState(): FoodState =
    when {
        any { it in preservedWords } -> FoodState.Preserved
        any { it in rawWords } -> FoodState.Raw
        any { it in cookedWords } -> FoodState.Cooked
        else -> FoodState.Plain
    }

private val rawWords = setOf("raw", "fresh", "natural")
private val cookedWords =
    setOf("cooked", "boiled", "steamed", "stewed", "roasted", "fried", "baked", "grilled")

/** Filled food, such as filled pasta, is not the plain food either. */
private val preservedWords = setOf("dried", "dry", "canned", "smoked", "pickled", "filled")

/** Words for a part of any food, which do not say what the food is. */
private val portionWords = setOf("clove", "fillet", "floret", "piece", "slice", "stalk", "wedge")

private val descriptionStart = Regex("""[,(]| with | in """)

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
