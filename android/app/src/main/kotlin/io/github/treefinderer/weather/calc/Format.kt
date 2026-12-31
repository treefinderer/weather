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
    private val fullDayFormat = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

    // Math.round matches JavaScript (halves go up); kotlin.math.round doesn't.
    fun whole(value: Double) = Math.round(value).toString()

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
        else -> trimmed(mm) + " mm"
    }

    fun snow(cm: Double?, unit: TemperatureUnit) = when {
        cm == null -> NONE
        unit == TemperatureUnit.F -> BigDecimal(cm / 2.54).setScale(1, RoundingMode.HALF_UP).toPlainString() + " in"
        else -> trimmed(cm) + " cm"
    }

    /** At most 1 decimal, without a trailing zero. */
    private fun trimmed(value: Double) = BigDecimal.valueOf(Math.round(value * 10), 1).stripTrailingZeros().toPlainString()

    /** 12 is "1.2". */
    fun tenths(value: Long): String = BigDecimal.valueOf(value, 1).toPlainString()

    /** Always 1 decimal. */
    fun oneDecimal(value: Double): String = BigDecimal.valueOf(Math.round(value * 10), 1).toPlainString()

    /** PM2.5 in µg/m³, without the unit. */
    fun pm25(value: Double?) = if (value == null) NONE else oneDecimal(value)

    /** A day's or a period's bright sun: "3.4 h". */
    fun sunshine(seconds: Double) = BigDecimal.valueOf(Math.round(seconds / 360), 1).toPlainString() + " h"

    /** Hours of daylight to the nearest minute: "6h 05m". */
    fun daylight(hours: Double?): String {
        if (hours == null) return NONE
        val minutes = Math.round(hours * 60)
        return "${minutes / 60}h ${"%02d".format(Locale.US, minutes % 60)}m"
    }

    /** A whole number with commas: "1,500". */
    fun grouped(value: Double): String = "%,d".format(Locale.US, Math.round(value))

    fun humidity(percent: Double?) = if (percent == null) NONE else whole(percent) + "%"

    /** "Oct 24", in English whatever the phone's language. */
    fun day(date: LocalDate): String = dayFormat.format(date)

    /** "Oct 24", or "Oct 24, 2026" [withYear], which lists over two calendar years need. */
    fun day(date: LocalDate, withYear: Boolean): String = if (withYear) fullDay(date) else day(date)

    /** "Oct 24, 2026". */
    fun fullDay(date: LocalDate): String = fullDayFormat.format(date)

    /** A chart value: the user's unit to 1 decimal, never -0.0. */
    fun chartValue(celsius: Double?, unit: TemperatureUnit): Double? = celsius?.let { rounded(inUnit(it, unit)) }

    fun chartWind(metresPerSecond: Double?, unit: TemperatureUnit): Double? =
        metresPerSecond?.let { rounded(it * if (unit == TemperatureUnit.F) 2.236936 else 3.6) }

    fun chartHumidity(percent: Double?): Double? = percent?.let(::rounded)

    private fun rounded(value: Double) = Math.round(value * 10) / 10.0 + 0.0

    /** A chart value rounded again for the spoken summary. */
    fun chartTemperature(value: Double, unit: TemperatureUnit) = whole(value) + "°" + unit.name
}
