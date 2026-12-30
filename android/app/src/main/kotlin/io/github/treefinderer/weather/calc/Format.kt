package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.TemperatureUnit
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Shown for a missing value. */
const val NONE = "–"

/** Metric values as text in the user's unit, matching `Wx.fmt` in the website's common.js. */
object Format {
    private val dayFormat = DateTimeFormatter.ofPattern("MMM d", Locale.US)

    // Math.round matches JavaScript (halves go up); kotlin.math.round doesn't.
    private fun whole(value: Double) = Math.round(value).toString()

    fun inUnit(celsius: Double, unit: TemperatureUnit) =
        if (unit == TemperatureUnit.F) celsius * 9 / 5 + 32 else celsius

    fun temperature(celsius: Double?, unit: TemperatureUnit) =
        if (celsius == null) NONE else whole(inUnit(celsius, unit)) + "°" + unit.name

    fun wind(metresPerSecond: Double?, unit: TemperatureUnit) = when {
        metresPerSecond == null -> NONE
        unit == TemperatureUnit.F -> whole(metresPerSecond * 2.236936) + " mph"
        else -> whole(metresPerSecond * 3.6) + " km/h"
    }

    fun precipitation(mm: Double?, unit: TemperatureUnit) = when {
        mm == null -> NONE
        // Rounds the double's exact value, as toFixed(2) does.
        unit == TemperatureUnit.F -> BigDecimal(mm / 25.4).setScale(2, RoundingMode.HALF_UP).toPlainString() + " in"
        else -> BigDecimal.valueOf(Math.round(mm * 10), 1).stripTrailingZeros().toPlainString() + " mm"
    }

    fun humidity(percent: Double?) = if (percent == null) NONE else whole(percent) + "%"

    /** "Oct 24", in English whatever the phone's language. */
    fun day(date: LocalDate): String = dayFormat.format(date)

    /** A chart value: the user's unit to 1 decimal, never -0.0. */
    fun chartValue(celsius: Double?, unit: TemperatureUnit): Double? =
        celsius?.let { Math.round(inUnit(it, unit) * 10) / 10.0 + 0.0 }

    /** A chart value rounded again for the spoken summary. */
    fun chartTemperature(value: Double, unit: TemperatureUnit) = whole(value) + "°" + unit.name
}
