package io.github.treefinderer.weather.calc

import java.time.LocalDate

/**
 * Hours of daylight at a latitude, 0 in polar night and 24 in polar day, or null without a usable latitude. Matches
 * `Wx.daylight` in the website's common.js. StrictMath gives every phone the same result, within a
 * billionth of an hour of the browser's.
 */
fun daylight(lat: Double?, date: LocalDate): Double? {
    if (lat == null || lat < -90 || lat > 90) return null
    val g = 2 * Math.PI / date.lengthOfYear() * (date.dayOfYear - 1)
    val declination = 0.006918 - 0.399912 * StrictMath.cos(g) + 0.070257 * StrictMath.sin(g) - 0.006758 * StrictMath.cos(2 * g) +
        0.000907 * StrictMath.sin(2 * g) - 0.002697 * StrictMath.cos(3 * g) + 0.00148 * StrictMath.sin(3 * g)
    val radians = Math.PI / 180
    val phi = lat * radians
    val x = (StrictMath.sin(-0.833 * radians) - StrictMath.sin(phi) * StrictMath.sin(declination)) /
        (StrictMath.cos(phi) * StrictMath.cos(declination))
    return when {
        x >= 1 -> 0.0
        x <= -1 -> 24.0
        else -> 24 * StrictMath.acos(x) / Math.PI
    }
}

/** A last day's daylight against the day before it, and what the website adds when the sun stays up or down. */
data class DaylightChange(val hours: Double, val note: String, val change: String)

/** Null without a usable latitude. The day before can be outside the period. */
fun daylightChange(lat: Double?, date: LocalDate): DaylightChange? {
    val hours = daylight(lat, date) ?: return null
    val before = date.minusDays(1)
    val seconds = Math.round((hours - daylight(lat, before)!!) * 3600)
    val size = Math.abs(seconds)
    val change = when {
        seconds == 0L -> "no change"
        else -> (if (seconds < 0) "−" else "+") + when {
            size < 60 -> "$size s"
            size % 60 == 0L -> "${size / 60} min"
            else -> "${size / 60} min ${size % 60} s"
        }
    }
    val note = if (hours == 24.0) " (sun doesn't set)" else if (hours == 0.0) " (sun doesn't rise)" else ""
    return DaylightChange(hours, note, "$change since ${Format.day(before)}")
}
