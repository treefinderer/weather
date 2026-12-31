package io.github.treefinderer.weather.data

import io.github.treefinderer.weather.model.AirPeriod
import io.github.treefinderer.weather.model.AirReading
import io.github.treefinderer.weather.model.AlertRange
import io.github.treefinderer.weather.model.AlertRule
import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.DailyPrecipitation
import io.github.treefinderer.weather.model.DailySunshine
import io.github.treefinderer.weather.model.EmailSettings
import io.github.treefinderer.weather.model.Picture
import io.github.treefinderer.weather.model.Place
import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.SeaReading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.Webcam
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
internal fun JsonObject.number(key: String): Double? = text(key)?.toDoubleOrNull()?.takeIf { it.isFinite() }?.plus(0.0)

internal fun JsonObject.flag(key: String): Boolean = text(key) == "true"

internal fun JsonObject.toEmailSettings() = EmailSettings(
    enabled = flag("enabled"),
    timezone = text("timezone").orEmpty(),
    // Out of these, only a value that isn't there would be another number.
    sendHour = long("send_hour")?.toInt() ?: 7,
    daily = flag("daily"),
    weekly = flag("weekly"),
    weeklyDay = long("weekly_day")?.toInt() ?: 1,
    cityIds = (this["digest_city_ids"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.toLongOrNull() },
)

internal fun JsonObject.toAlert(): AlertRule? {
    return AlertRule(
        id = long("id") ?: return null,
        range = AlertRange(
            cityId = long("city_id") ?: return null,
            metric = text("metric").orEmpty(),
            condition = text("condition").orEmpty(),
            slot = text("slot").orEmpty(),
            min = number("min_value") ?: return null,
            max = number("max_value") ?: return null,
        ),
    )
}

internal fun JsonObject.toCity(): City? {
    return City(
        id = long("id") ?: return null,
        name = text("name") ?: return null,
        admin1 = text("admin1"),
        country = text("country"),
        timezone = text("timezone"),
        lat = number("lat"),
        lon = number("lon"),
        webcam = webcam(),
    )
}

private fun JsonObject.address(key: String): String? = text(key)?.takeIf { it.startsWith("https://", ignoreCase = true) }

/** As `block` in the website's webcam.js: a camera counts only with both addresses. */
private fun JsonObject.webcam(): Webcam? = when (text("webcam_status")) {
    "none" -> Webcam.None
    "found" -> address("webcam_page_url")?.let { page -> address("webcam_player_url")?.let { Webcam.Found(text("webcam_title") ?: "Webcam", page, it) } }
    else -> null
}

/** A row of the pictures' table, or null when it can't be used. [path] is for the demo, whose rows leave it out but have a "url". */
internal fun JsonObject.toPicture(path: (LocalDate, Slot) -> String? = { _, _ -> text("storage_path") }): Picture? {
    val slot = slot() ?: return null
    val date = date() ?: return null
    val box = (this["bbox"] as? JsonArray)?.map { (it as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.takeIf(Double::isFinite) }
    return Picture(slot, date, text("layer").orEmpty(), box?.filterNotNull()?.takeIf { box.size == 4 && it.size == 4 }, path(date, slot) ?: return null, address("url"))
}

/**
 * The places in a geocoding reply, as `search` in cities.js keeps them: the service's own order, at most 10, and none
 * without a time zone or coordinates, because those can't be collected. A reply without results is an empty list.
 */
internal fun JsonElement.toPlaces(): List<Place> = (this as? JsonObject)?.get("results").objects().mapNotNull { it.toPlace() }.take(10)

private fun JsonObject.toPlace(): Place? {
    // Text that looks like a number doesn't count, as on the website.
    fun coordinate(key: String) = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.let { number(key) }
    return Place(
        id = long("id") ?: return null,
        name = text("name") ?: return null,
        admin1 = text("admin1"),
        country = text("country"),
        lat = coordinate("latitude") ?: return null,
        lon = coordinate("longitude") ?: return null,
        timezone = text("timezone") ?: return null,
    )
}

private fun JsonObject.slot(): Slot? = Slot.entries.find { it.key == text("slot") }

private fun JsonObject.date(): LocalDate? = try {
    text("local_date")?.let(LocalDate::parse)
} catch (_: DateTimeParseException) {
    null
}

internal fun JsonObject.toReading(): Reading? {
    return Reading(
        provider = Provider.entries.find { it.key == text("source") } ?: return null,
        slot = slot() ?: return null,
        date = date() ?: return null,
        temperatureC = number("temperature_c"),
        feelsLikeC = number("feels_like_c"),
        humidityPct = number("humidity_pct"),
        windSpeedMs = number("wind_speed_ms"),
        precipitationMm = number("precipitation_mm"),
        weatherCode = text("weather_code"),
    )
}

internal fun JsonElement?.toReadings(): List<Reading> = objects().mapNotNull { it.toReading() }

internal fun JsonObject.toAir(): AirReading? {
    return AirReading(
        slot = slot() ?: return null,
        date = date() ?: return null,
        aqi = number("european_aqi"),
        pm25 = number("pm2_5_ugm3"),
        uv = number("uv_index"),
        alder = number("alder_pollen"),
        birch = number("birch_pollen"),
        grass = number("grass_pollen"),
    )
}

/** UV and pollen count as recorded when any row has the field, or when there are no rows to tell. */
internal fun List<JsonObject>.toAirPeriod() = AirPeriod(mapNotNull { it.toAir() }, isEmpty() || any { "uv_index" in it })

internal fun JsonObject.toSea(): SeaReading? {
    return SeaReading(slot() ?: return null, date() ?: return null, number("sea_surface_temperature_c"))
}

internal fun JsonObject.toPrecipitation(): DailyPrecipitation? {
    return DailyPrecipitation(date() ?: return null, number("precip_mm"), number("snow_cm"))
}

internal fun JsonObject.toSunshine(): DailySunshine? = date()?.let { DailySunshine(it, number("sunshine_s")) }
