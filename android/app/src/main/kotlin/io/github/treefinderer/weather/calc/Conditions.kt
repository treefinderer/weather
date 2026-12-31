package io.github.treefinderer.weather.calc

import java.util.Locale

/** Readable labels for weather codes, matching `Wx.condition` in the website's common.js. */
object Conditions {
    // Open-Meteo stores WMO numbers.
    private val wmo = listOf(
        0..0 to "Clear", 1..1 to "Mostly clear", 2..2 to "Partly cloudy", 3..3 to "Cloudy", 45..48 to "Fog",
        51..57 to "Drizzle", 61..67 to "Rain", 80..82 to "Rain", 71..77 to "Snow", 85..86 to "Snow", 95..99 to "Thunderstorm",
    )
    private val digits = Regex("^[0-9]+$")
    private val suffix = Regex("_(day|night|polartwilight)$")

    /** The label for a code, or [NONE] for a missing or unknown one. */
    fun label(code: String?): String {
        val text = code?.trim()?.lowercase(Locale.ROOT) ?: return NONE
        if (digits.matches(text)) {
            val number = text.toIntOrNull() ?: return NONE
            return wmo.firstOrNull { number in it.first }?.second ?: NONE
        }
        // MET Norway stores symbol codes.
        val base = text.replace(suffix, "")
        return when {
            "thunder" in base -> "Thunderstorm"
            "sleet" in base -> "Sleet"
            "snow" in base -> "Snow"
            "rain" in base -> "Rain"
            base == "fog" -> "Fog"
            base == "partlycloudy" -> "Partly cloudy"
            base == "cloudy" -> "Cloudy"
            base == "fair" -> "Mostly clear"
            base == "clearsky" -> "Clear"
            else -> NONE
        }
    }
}
