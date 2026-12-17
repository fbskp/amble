package org.biskup.amble.data

import org.biskup.amble.core.SpeedRange
import java.util.Locale

/** Metric (m, km, km/h, cm) or imperial (ft, mi, mph, in), from the user's choice or, by default, the region. */
class Units(val isMetric: Boolean) {
    constructor(choice: UnitChoice, locale: Locale = Locale.getDefault()) : this(
        when (choice) {
            UnitChoice.Metric -> true
            UnitChoice.Imperial -> false
            UnitChoice.Automatic -> locale.country !in IMPERIAL_REGIONS
        },
    )

    /** Kilometres per unit of speed shown: 1 for km/h, a mile for mph. */
    val kmPerSpeedUnit: Double get() = if (isMetric) 1.0 else SpeedRange.KM_PER_MILE
    val speedSymbol: String get() = if (isMetric) "km/h" else "mph"
    fun speed(kmh: Double): Double = kmh / kmPerSpeedUnit

    /** One decimal, in the user's number format (3,5 in German). */
    fun speedValue(kmh: Double): String = number(speed(kmh), 1)
    fun speedText(kmh: Double): String = "${speedValue(kmh)} $speedSymbol"

    /**
     * Whole metres below 1 km and kilometres with two decimals above; in imperial, whole feet below
     * a tenth of a mile and miles with two decimals above.
     */
    fun distance(meters: Double): String {
        if (isMetric) {
            return if (meters < 1000) "${Math.round(meters)} m" else "${number(meters / 1000, 2)} km"
        }
        val miles = meters / (SpeedRange.KM_PER_MILE * 1000)
        return if (miles < 0.1) "${Math.round(meters / 0.3048)} ft" else "${number(miles, 2)} mi"
    }

    /** A lifetime total: kilometres or miles with one decimal. */
    fun totalDistance(meters: Double): String {
        val value = if (isMetric) meters / 1000 else meters / (SpeedRange.KM_PER_MILE * 1000)
        return "${number(value, 1)} ${if (isMetric) "km" else "mi"}"
    }

    /** A step length: centimetres, or inches. */
    fun stepLength(cm: Double): String = if (isMetric) "${Math.round(cm)} cm" else "${Math.round(cm / 2.54)} in"

    /** A body height: centimetres, or feet and inches. */
    fun height(cm: Double): String {
        if (isMetric) return "${Math.round(cm)} cm"
        val inches = Math.round(cm / 2.54).toInt()
        return "${inches / 12} ft ${inches % 12} in"
    }

    /** What one press of a length stepper adds: a centimetre, or an inch. */
    val lengthStepCm: Double get() = if (isMetric) 1.0 else 2.54

    companion object {
        /** Regions that show miles: the United States, the United Kingdom, Liberia and Myanmar. */
        private val IMPERIAL_REGIONS = setOf("US", "GB", "LR", "MM")

        fun number(value: Double, fractionDigits: Int): String =
            String.format(Locale.getDefault(), "%,.${fractionDigits}f", value)
    }
}
