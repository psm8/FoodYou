package com.maksimowiczm.foodyou.common.domain

import kotlinx.serialization.Serializable

/**
 * Represents a volume amount.
 *
 * Internally, volume is stored as milliliters.
 */
@Serializable
class Volume(val milliliters: Double, val unit: VolumeUnit) : Comparable<Volume> {
    fun toDouble(unit: VolumeUnit): Double = unit.fromMilliliters(milliliters)

    fun inUnit(unit: VolumeUnit): Volume = ofMilliliters(milliliters, unit)

    operator fun plus(other: Volume): Volume = ofMilliliters(milliliters + other.milliliters, unit)

    operator fun minus(other: Volume): Volume = ofMilliliters(milliliters - other.milliliters, unit)

    operator fun times(multiplier: Double): Volume {
        require(multiplier.isFinite()) { "Multiplier must be finite" }
        require(multiplier >= 0.0) { "Multiplier must be non-negative" }
        return ofMilliliters(milliliters * multiplier, unit)
    }

    operator fun div(divisor: Double): Volume {
        require(divisor.isFinite()) { "Divisor must be finite" }
        require(divisor > 0.0) { "Divisor must be greater than zero" }
        return ofMilliliters(milliliters / divisor, unit)
    }

    operator fun div(other: Volume): Double {
        require(other.milliliters > 0.0) { "Cannot divide by zero volume" }
        return milliliters / other.milliliters
    }

    override operator fun compareTo(other: Volume): Int = milliliters.compareTo(other.milliliters)

    override fun toString(): String = "${toDouble(unit)} ${unit.symbol}"

    override fun equals(other: Any?): Boolean = other is Volume && milliliters == other.milliliters

    override fun hashCode(): Int = milliliters.hashCode()

    companion object {
        private val PARSE_REGEX = Regex("""^([\d.,]+)\s*(.+)$""")

        /** Liters and their parts become milliliters, because the app shows no larger unit. */
        fun parseOrNull(value: String): Volume? {
            val match = PARSE_REGEX.matchEntire(value.trim()) ?: return null
            val (amountStr, unitStr) = match.destructured
            val amount = amountStr.toDecimalAmountOrNull() ?: return null
            val metric = millilitersInMetricUnitOrNull(unitStr.lowercase().removeSuffix("."))
            return try {
                if (metric != null) milliliters(amount * metric)
                else VolumeUnit.fromSymbolOrNull(unitStr)?.let { from(amount, it) }
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        fun parse(value: String): Volume =
            requireNotNull(parseOrNull(value)) { "Invalid volume format: $value" }

        fun from(value: Double, unit: VolumeUnit): Volume =
            ofMilliliters(unit.toMilliliters(value), unit)

        fun milliliters(value: Double): Volume = from(value, VolumeUnit.Milliliters)

        fun fluidOunces(value: Double): Volume = from(value, VolumeUnit.FluidOunces)

        private fun millilitersInMetricUnitOrNull(symbol: String): Int? =
            when (symbol) {
                "l",
                "lt",
                "ltr",
                "liter",
                "liters",
                "litre",
                "litres",
                "litr",
                "litry" -> 1_000
                "dl",
                "deciliter",
                "deciliters",
                "decilitre",
                "decilitres" -> 100
                "cl",
                "centiliter",
                "centiliters",
                "centilitre",
                "centilitres" -> 10
                else -> null
            }

        private fun ofMilliliters(value: Double, unit: VolumeUnit): Volume {
            require(value.isFinite()) { "Volume must be finite" }
            require(value >= 0.0) { "Volume cannot be negative" }
            return Volume(value, unit)
        }
    }
}

@Serializable
enum class VolumeUnit {
    Milliliters,
    FluidOunces;

    val symbol: String
        get() =
            when (this) {
                Milliliters -> "ml"
                FluidOunces -> "floz"
            }

    fun toMilliliters(value: Double): Double =
        when (this) {
            Milliliters -> value
            FluidOunces -> value * MILLILITERS_IN_FLUID_OUNCE
        }

    fun fromMilliliters(value: Double): Double =
        when (this) {
            Milliliters -> value
            FluidOunces -> value / MILLILITERS_IN_FLUID_OUNCE
        }

    companion object {
        fun fromSymbolOrNull(symbol: String): VolumeUnit? =
            when (symbol.lowercase().trim().replace(".", "").replace(" ", "")) {
                "ml",
                "mlt",
                "milliliters",
                "millilitre",
                "millilitres",
                "mltr",
                "cc",
                "cm3" -> Milliliters
                "floz",
                "fluidounces",
                "fluidounce",
                "oz",
                "fluidoz",
                "flounce",
                "flounces",
                "ozfl" -> FluidOunces
                else -> null
            }

        private const val MILLILITERS_IN_FLUID_OUNCE = 29.5735
    }
}

fun Double.toVolume(unit: VolumeUnit): Volume = Volume.from(this, unit)

inline val Volume.fluidOunces: Double
    get() = toDouble(VolumeUnit.FluidOunces)

inline val Int.milliliters: Volume
    get() = Volume.milliliters(toDouble())

inline val Double.milliliters: Volume
    get() = Volume.milliliters(this)

inline val Int.fluidOunces: Volume
    get() = Volume.fluidOunces(toDouble())

inline val Double.fluidOunces: Volume
    get() = Volume.fluidOunces(this)
