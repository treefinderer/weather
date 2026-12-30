package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.HistoryRows
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.TemperatureUnit
import java.time.Instant
import java.time.LocalDate

/** A city's name, with its country, or its region, when another of [cities] has the same name. */
fun shortName(city: City, cities: List<City>): String {
    val twins = cities.filter { it.id != city.id && it.name == city.name }
    if (twins.isEmpty()) return city.name
    return "${city.name}, ${(if (twins.any { it.country.orEmpty() == city.country.orEmpty() }) city.admin1 else city.country).orEmpty()}"
}

/** The cities that [cityId] can be compared with, in the list's order. Empty when there is nothing to compare with. */
fun comparableCities(cityId: Long, cities: List<City>): List<City> = if (cities.size < 2) emptyList() else cities.filter { it.id != cityId }

/**
 * The second city of a comparison, and how both are named beside each other. [rows] are its readings for the main city's
 * dates, and [today] is its own date.
 */
data class Comparison(val mainName: String, val name: String, val lat: Double?, val today: LocalDate, val rows: Part<HistoryRows>) {
    val failed: Boolean get() = rows is Part.Failed

    /** What to say under the picker, or null. It is an error when [failed]. */
    val message: String?
        get() = when (rows) {
            is Part.Loading -> "Loading $name…"
            is Part.Ready -> if (rows.value.readings.isEmpty()) "No readings for $name in this period." else null
            is Part.Failed, is Part.NotOffered -> couldNotLoad(name)
        }

    companion object {
        /** Also what stays under the picker when the demo doesn't have the second city, which ends the comparison. */
        fun couldNotLoad(name: String) = "Couldn't load $name's readings."
    }
}

fun comparison(main: City, other: City, cities: List<City>, now: Instant, rows: Part<HistoryRows>) =
    Comparison(shortName(main, cities), shortName(other, cities), other.lat, todayIn(other.timezone, now), rows)

/** The Difference tile: "Oslo 1.4°C warmer", or a dash. */
data class Difference(val value: String, val caption: String) {
    val label: String get() = "Difference"
}

/** The mean of the second city minus the main one, over every date and slot where both have a temperature. */
internal fun difference(group: Grouped, other: Grouped?, name: String, unit: TemperatureUnit): Difference {
    // Newest first and Day before Night, so the sum adds in the website's order.
    val gaps = group.dates.flatMap { date ->
        Slot.entries.mapNotNull { slot ->
            val main = group.reading(date, slot, Reading::temperatureC)
            val second = other?.reading(date, slot, Reading::temperatureC)
            if (main == null || second == null) null else second - main
        }
    }
    if (gaps.isEmpty()) return Difference(NONE, "No shared readings in this period")
    // A difference in °F has no offset.
    val mean = gaps.fold(0.0) { sum, gap -> sum + gap } / gaps.size * (if (unit == TemperatureUnit.F) 9.0 / 5 else 1.0)
    val tenths = Math.round(mean * 10)
    return Difference(
        if (tenths == 0L) "$name about the same" else "$name ${Format.tenths(Math.abs(tenths))}°${unit.name} ${if (tenths < 0) "colder" else "warmer"}",
        "On average over ${gaps.size} shared ${if (gaps.size == 1) "reading" else "readings"}",
    )
}
