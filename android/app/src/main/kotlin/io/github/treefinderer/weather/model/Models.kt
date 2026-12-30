package io.github.treefinderer.weather.model

import java.time.LocalDate

enum class TemperatureUnit { C, F }

/** The services that record readings, in the website's order. */
enum class Provider(val key: String, val label: String) {
    OPEN_METEO("open-meteo", "Open-Meteo"),
    MET_NORWAY("met-norway", "MET Norway"),
}

enum class Slot(val key: String, val label: String) {
    DAY("day", "Day (12pm)"),
    NIGHT("night", "Night (12am)"),
}

/** What History shows: one provider, or the average of both when [provider] is null. */
enum class SourceChoice(val label: String, val provider: Provider?) {
    AVERAGE("Average", null),
    OPEN_METEO("Open-Meteo", Provider.OPEN_METEO),
    MET_NORWAY("MET Norway", Provider.MET_NORWAY),
}

enum class Period(val label: String, val days: Long) {
    WEEK("Last 7 days", 7),
    MONTH("Last 30 days", 30),
    QUARTER("Last 90 days", 90),
    YEAR("Last 12 months", 365),
}

data class City(
    val id: Long,
    val name: String,
    val admin1: String? = null,
    val country: String? = null,
    val timezone: String? = null,
) {
    /** "Oslo, Oslo, Norway", skipping empty parts. */
    val place: String get() = listOf(name, admin1, country).filterNot { it.isNullOrEmpty() }.joinToString(", ")
}

/** One stored reading. Values are metric, and any can be missing. */
data class Reading(
    val provider: Provider,
    val slot: Slot,
    val date: LocalDate,
    val temperatureC: Double? = null,
    val feelsLikeC: Double? = null,
    val humidityPct: Double? = null,
    val windSpeedMs: Double? = null,
    val precipitationMm: Double? = null,
    val weatherCode: String? = null,
)

data class CityWithLatest(val city: City, val latest: List<Reading>)

data class CityList(val unit: TemperatureUnit, val cities: List<CityWithLatest>)
