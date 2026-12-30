package io.github.treefinderer.weather.data

import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.Slot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.LocalDate
import java.time.format.DateTimeParseException

// Reads the rows the tables and the demo function share. Unknown fields are ignored and unusable rows skipped.

/** Throws SerializationException when [text] isn't JSON. */
internal fun parseJson(text: String): JsonElement = Json.parseToJsonElement(text)

internal fun JsonElement?.objects(): List<JsonObject> = (this as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }

internal fun JsonObject.long(key: String): Long? = text(key)?.toLongOrNull()

// Adding 0.0 turns -0.0 into 0.0, so ties compare as in JavaScript.
private fun JsonObject.number(key: String): Double? = text(key)?.toDoubleOrNull()?.takeIf { it.isFinite() }?.plus(0.0)

internal fun JsonObject.toCity(): City? {
    return City(
        id = long("id") ?: return null,
        name = text("name") ?: return null,
        admin1 = text("admin1"),
        country = text("country"),
        timezone = text("timezone"),
    )
}

internal fun JsonObject.toReading(): Reading? {
    return Reading(
        provider = Provider.entries.find { it.key == text("source") } ?: return null,
        slot = Slot.entries.find { it.key == text("slot") } ?: return null,
        date = try {
            LocalDate.parse(text("local_date") ?: return null)
        } catch (_: DateTimeParseException) {
            return null
        },
        temperatureC = number("temperature_c"),
        feelsLikeC = number("feels_like_c"),
        humidityPct = number("humidity_pct"),
        windSpeedMs = number("wind_speed_ms"),
        precipitationMm = number("precipitation_mm"),
        weatherCode = text("weather_code"),
    )
}

internal fun JsonElement?.toReadings(): List<Reading> = objects().mapNotNull { it.toReading() }
