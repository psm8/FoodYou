package com.maksimowiczm.foodyou.common.domain

private val DECIMAL_COMMA_REGEX = Regex("""0,\d+|\d+,\d{1,2}""")

/**
 * Reads a number with a decimal point or a decimal comma. Null when the comma may separate
 * thousands, because `1,000` is one in some countries and a thousand in others.
 */
internal fun String.toDecimalAmountOrNull(): Double? =
    if (DECIMAL_COMMA_REGEX.matches(this)) replace(',', '.').toDouble() else toDoubleOrNull()
