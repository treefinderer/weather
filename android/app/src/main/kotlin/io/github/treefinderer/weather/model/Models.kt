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
    val lat: Double? = null,
    val lon: Double? = null,
    /** Null while no camera has been looked for. */
    val webcam: Webcam? = null,
) {
    /** "Oslo, Oslo, Norway", skipping empty parts. */
    val place: String get() = listOf(name, admin1, country).filterNot { it.isNullOrEmpty() }.joinToString(", ")
}

/** What the server found for a city. */
sealed interface Webcam {
    /** No camera near the city. */
    data object None : Webcam

    /** Both addresses are https. The player's is loaded only when the user asks for it. */
    data class Found(val name: String, val page: String, val player: String) : Webcam
}

/** A search result that can be added: Open-Meteo gives each place an id, which is also the city's id in the app. */
data class Place(
    val id: Long,
    val name: String,
    val admin1: String?,
    val country: String?,
    val lat: Double,
    val lon: Double,
    val timezone: String,
) {
    /** "Oslo, Norway": what follows the name, to tell two places with one name apart. */
    val region: String get() = listOf(admin1, country).filterNot { it.isNullOrEmpty() }.joinToString(", ")
    val label: String get() = asCity().place

    fun asCity() = City(id, name, admin1, country, timezone, lat, lon)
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

/** Air quality, UV and pollen at one time. UV and pollen are null when they weren't recorded. */
data class AirReading(
    val slot: Slot,
    val date: LocalDate,
    val aqi: Double? = null,
    val pm25: Double? = null,
    val uv: Double? = null,
    val alder: Double? = null,
    val birch: Double? = null,
    val grass: Double? = null,
)

/** The sea's temperature at one time. Null means not coastal. */
data class SeaReading(val slot: Slot, val date: LocalDate, val temperatureC: Double?)

/** One finished day's rain and snow. */
data class DailyPrecipitation(val date: LocalDate, val precipitationMm: Double?, val snowCm: Double?)

/** One finished day's bright sun. */
data class DailySunshine(val date: LocalDate, val seconds: Double?)

/**
 * A city's satellite picture. [path] names its file for good, and [address] gives it out for an hour; null when the server
 * gave none. [box] is the picture's area: its lowest latitude and longitude, then its highest.
 */
data class Picture(val slot: Slot, val date: LocalDate, val layer: String, val box: List<Double>?, val path: String, val address: String?)

/** A period's pictures, oldest first. [failed] when none of them got an address. */
data class Pictures(val rows: List<Picture>, val failed: Boolean = false)

/** One optional part of a city's weather, which loads and fails apart from the rest. */
sealed interface Part<out T> {
    data object Loading : Part<Nothing>
    data object Failed : Part<Nothing>

    /** The server doesn't have it, so nothing about it shows. */
    data object NotOffered : Part<Nothing>
    data class Ready<T>(val value: T) : Part<T>
}

/** A period's air rows. [hasUv] is false when they came without the UV and pollen fields. */
data class AirPeriod(val rows: List<AirReading>, val hasUv: Boolean = true)

/** The optional parts of one city's period. */
data class Weather(
    val air: Part<AirPeriod> = Part.Loading,
    val sea: Part<List<SeaReading>> = Part.Loading,
    val precipitation: Part<List<DailyPrecipitation>> = Part.Loading,
    val sunshine: Part<List<DailySunshine>> = Part.Loading,
    val pictures: Part<Pictures> = Part.Loading,
)

/** One city's period: the readings, and what has arrived of the rest. */
data class HistoryRows(val readings: List<Reading>, val weather: Weather = Weather())

/** The newest row of an optional table. [row] is null when the city has none yet. */
data class Latest<T>(val row: T?)

/** A card's optional rows. Null while one hasn't arrived, or when it failed. */
data class CardWeather(
    val air: Latest<AirReading>? = null,
    val sea: Latest<SeaReading>? = null,
    val sunshine: Latest<DailySunshine>? = null,
    /** The newest picture, or null when the city has none yet. */
    val picture: Part<Picture?> = Part.Loading,
)

data class CityWithLatest(val city: City, val latest: List<Reading>, val weather: CardWeather = CardWeather())

/** [unitRead] is false when the unit couldn't be read, and [unit] is only °C for want of it. */
data class CityList(val unit: TemperatureUnit, val cities: List<CityWithLatest>, val unitRead: Boolean = true)

/** One notification_settings row. [cityIds] are the digests' cities; null means every followed one. */
data class EmailSettings(
    val enabled: Boolean,
    val timezone: String,
    val sendHour: Int,
    val daily: Boolean,
    val weekly: Boolean,
    /** 1 is Monday. */
    val weeklyDay: Int,
    val cityIds: List<Long>?,
)

/** What a range alert says, in metric values. The words are the database's own. */
data class AlertRange(val cityId: Long, val metric: String, val condition: String, val slot: String, val min: Double, val max: Double)

/** One alert_rules row. */
data class AlertRule(val id: Long, val range: AlertRange)

/** What the email screen needs. Unless [allowed], the account can't have emails yet and nothing else counts. */
data class EmailAccount(val allowed: Boolean, val settings: EmailSettings?, val alerts: List<AlertRule>, val cities: List<FollowedCity>)

data class FollowedCity(val id: Long, val name: String)

/** One turn of the chat, as the assistant gets it. */
data class ChatTurn(val byUser: Boolean, val text: String) {
    /** Without what was said, which is never logged. */
    override fun toString() = if (byUser) "question" else "answer"
}
