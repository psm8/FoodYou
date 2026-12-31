package com.maksimowiczm.foodyou.openfoodfacts.infrastructure

import com.maksimowiczm.foodyou.common.domain.VolumeUnit
import com.maksimowiczm.foodyou.common.domain.WeightUnit
import com.maksimowiczm.foodyou.common.domain.food.AbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.domain.milliliters

private val MULTIPACK_REGEX = Regex("""([1-9]\d*)\s*[x×*]\s*(.+)""", RegexOption.IGNORE_CASE)
private val SIZE_REGEX = Regex("""([\d.,]+)\s*(.+)""")
private val DECIMAL_REGEX = Regex("""[\d.]+|0,\d+|\d+,\d{1,3}""")
private val THOUSANDS_REGEX = Regex("""\d+[.,]\d{3}""")
private val COMMA_THOUSANDS_REGEX = Regex("""[1-9]\d*,\d{3}""")

/** Like [parseSizeOrNull], and also reads multipacks such as `6 x 1.5 l`. */
internal fun parsePackageSizeOrNull(text: String): AbsoluteQuantity? {
    val multipack = MULTIPACK_REGEX.matchEntire(text.trim())
    val (count, size) = multipack?.destructured ?: return parseSizeOrNull(text)
    return parseSizeOrNull(size)?.times(count.toDouble())
}

/**
 * Reads sizes as people all over the world type them. Null when a point or comma may separate
 * thousands, because a wrong size is worse than none: `1.000 g` is a kilogram in some countries,
 * while nobody means a thousand by `1.000 kg` or `1,500 l`. Ounces are American, so only a comma
 * separates thousands there.
 */
internal fun parseSizeOrNull(text: String): AbsoluteQuantity? {
    val (typed, unitText) = SIZE_REGEX.matchEntire(text.trim())?.destructured ?: return null
    if (!DECIMAL_REGEX.matches(typed)) return null

    val number = typed.replace(',', '.')
    val amount = number.toDoubleOrNull() ?: return null
    // Also takes away a non-breaking space, which the regex leaves.
    val unit = unitText.trim()
    inKilogramsOrLitersOrNull(amount, unit)?.let {
        return it
    }
    if (COMMA_THOUSANDS_REGEX.matches(typed)) return null
    val size = inPartsOfLitersOrNull(amount, unit) ?: AbsoluteQuantity.parseOrNull("$number $unit")
    return size?.takeUnless { it.isInGramsOrMilliliters && THOUSANDS_REGEX.matches(typed) }
}

private val AbsoluteQuantity.isInGramsOrMilliliters: Boolean
    get() =
        when (this) {
            is AbsoluteQuantity.Weight -> weight.unit == WeightUnit.Grams
            is AbsoluteQuantity.Volume -> volume.unit == VolumeUnit.Milliliters
        }

/** In grams or milliliters, because the app shows no larger unit. */
private fun inKilogramsOrLitersOrNull(amount: Double, unit: String): AbsoluteQuantity? =
    when (unit.lowercase().removeSuffix(".")) {
        "kg",
        "kgs",
        "kilo",
        "kilos",
        "kilogram",
        "kilograms",
        "kilogramme",
        "kilogrammes" -> (amount * 1_000).grams.toAbsoluteQuantity()
        "l",
        "lt",
        "ltr",
        "liter",
        "liters",
        "litre",
        "litres",
        "litr",
        "litry" -> (amount * 1_000).milliliters.toAbsoluteQuantity()
        else -> null
    }

private fun inPartsOfLitersOrNull(amount: Double, unit: String): AbsoluteQuantity? =
    when (unit.lowercase().removeSuffix(".")) {
        "dl",
        "deciliter",
        "deciliters",
        "decilitre",
        "decilitres" -> (amount * 100).milliliters.toAbsoluteQuantity()
        "cl",
        "centiliter",
        "centiliters",
        "centilitre",
        "centilitres" -> (amount * 10).milliliters.toAbsoluteQuantity()
        else -> null
    }
