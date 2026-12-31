package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.TemperatureUnit
import java.time.LocalDate

/** A city card's newest reading. [condition] is null when neither source's code is known. */
data class Headline(val temperature: String, val condition: String?, val caption: String, val slot: Slot, val date: LocalDate)

/** Matches `summary` in the website's cities.js. Null when there are no readings. */
fun headline(latest: List<Reading>, unit: TemperatureUnit): Headline? {
    // The newest date; on the same date, day is newer than night.
    val top = latest.maxWithOrNull(compareBy({ it.date }, { it.slot == Slot.DAY })) ?: return null
    val now = Provider.entries.mapNotNull { provider ->
        latest.find { it.provider == provider && it.slot == top.slot && it.date == top.date }
    }
    val withTemperature = now.filter { it.temperatureC != null }
    val average = if (withTemperature.isEmpty()) null else withTemperature.sumOf { it.temperatureC!! } / withTemperature.size
    // Open-Meteo's code wins when it maps to a condition; otherwise MET Norway's.
    val condition = now.map { Conditions.label(it.weatherCode) }.firstOrNull { it != NONE }
    val names = withTemperature.ifEmpty { now }.map { it.provider.label }
    val who = (if (names.size > 1 && withTemperature.isNotEmpty()) "Average of " else "") + names.joinToString(" and ")
    return Headline(
        temperature = Format.temperature(average, unit),
        condition = condition,
        caption = "$who · ${top.slot.label}, ${Format.day(top.date)}",
        slot = top.slot,
        date = top.date,
    )
}
