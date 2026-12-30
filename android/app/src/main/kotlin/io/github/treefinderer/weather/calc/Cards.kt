package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.TemperatureUnit
import java.time.LocalDate

/** A card's air quality: "32 · Fair", "–" without an index, or null when the city has no row yet. */
data class CardAir(val aqi: String?, val band: AqiBand?)

/** One source's part of a slot in a card's details. [date] is null when it has no reading. */
data class SourceReading(val provider: Provider, val date: String?, val values: List<Pair<String, String>>)

data class SlotReadings(val slot: Slot, val sources: List<SourceReading>)

/**
 * What a city card shows besides its headline, each null when it doesn't show. [airWhen] and [seaWhen] are a value's own
 * slot and date when they differ from the headline's.
 */
data class CardExtras(
    val air: CardAir?,
    val airWhen: String?,
    val uv: String?,
    val pollen: String?,
    val sunshine: String?,
    val sea: String?,
    val seaWhen: String?,
    /** Behind Show details. */
    val pm25: String?,
    val readings: List<SlotReadings>,
) {
    val hasDetails: Boolean get() = pm25 != null || readings.isNotEmpty()
}

/** Matches `airLine`, `uvpChip`, `sunLine`, `seaLine` and `entry` in the website's cities.js. [today] is the city's date. */
fun cardExtras(card: CityWithLatest, headline: Headline?, unit: TemperatureUnit, today: LocalDate): CardExtras {
    fun whenDiffers(slot: Slot, date: LocalDate) =
        if (headline != null && headline.slot == slot && headline.date == date) null else "${slot.label}, ${Format.day(date)}"

    val air = card.weather.air?.row
    val pollen = air?.let { row -> Pollen.entries.mapNotNull { type -> type.of(row)?.takeIf(Pollen::counts)?.let { type to it } } }.orEmpty()
    val level = pollen.maxOfOrNull { (type, value) -> Pollen.LEVELS.indexOf(type.band(value)) }
    val sun = card.weather.sunshine?.row
    val sea = card.weather.sea?.row?.takeIf { it.temperatureC != null }
    return CardExtras(
        air = card.weather.air?.let { CardAir(air?.let { row -> row.aqi?.let { "${Format.whole(it)} · ${AqiBand.of(it).label}" } ?: NONE }, air?.aqi?.let(AqiBand::of)) },
        airWhen = air?.let { whenDiffers(it.slot, it.date) },
        uv = air?.uv?.let { "UV ${Format.whole(it)} · ${uvBand(it)}" },
        // Every type at the highest level reached, the highest value first.
        pollen = level?.let {
            val names = pollen.filter { (type, value) -> Pollen.LEVELS.indexOf(type.band(value)) == level }.sortedByDescending { it.second }
            "Pollen: ${Pollen.LEVELS[level]} (${names.joinToString(", ") { it.first.label }})"
        },
        sunshine = sun?.seconds?.let {
            "Sunshine ${if (sun.date == today.minusDays(1)) "yesterday" else Format.day(sun.date)}: ${Format.sunshine(it)}"
        },
        sea = sea?.let { "Sea: ${Format.temperature(it.temperatureC, unit)}" },
        seaWhen = sea?.let { whenDiffers(it.slot, it.date) },
        pm25 = air?.let { row -> Format.pm25(row.pm25).let { if (it == NONE) NONE else "$it µg/m³" } },
        readings = if (card.latest.isEmpty()) emptyList() else Slot.entries.map { slot ->
            SlotReadings(slot, Provider.entries.map { provider -> source(provider, card.latest.find { it.provider == provider && it.slot == slot }, unit) })
        },
    )
}

private fun source(provider: Provider, reading: Reading?, unit: TemperatureUnit) = SourceReading(
    provider,
    reading?.let { Format.day(it.date) },
    if (reading == null) emptyList() else listOf(
        "Temperature" to Format.temperature(reading.temperatureC, unit),
        "Feels like" to Format.temperature(reading.feelsLikeC, unit),
        "Humidity" to Format.humidity(reading.humidityPct),
        "Wind" to Format.wind(reading.windSpeedMs, unit),
        "Precipitation" to Format.precipitation(reading.precipitationMm, unit),
    ),
)
