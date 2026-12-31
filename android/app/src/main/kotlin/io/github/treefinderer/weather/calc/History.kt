package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.AirReading
import io.github.treefinderer.weather.model.HistoryRows
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import java.time.LocalDate

/** Dates on one table page. */
const val TABLE_ROWS = 31

/** [caption] is null when there is no value. */
data class Tile(val slot: Slot, val label: String, val value: String, val caption: String?)

/** One slot of one date, as text. */
data class Cells(
    val temperature: String,
    val feelsLike: String,
    val humidity: String,
    val wind: String,
    val precipitation: String,
    val conditions: String,
    /** Null while the period has no air quality to show or to miss. */
    val air: AirCells? = null,
) {
    /** The fields an open table row adds, in order. */
    val details: List<Pair<String, String>>
        get() = listOf(
            "Feels like" to feelsLike, "Humidity" to humidity, "Wind" to wind,
            "Precipitation" to precipitation, "Conditions" to conditions,
        ) + if (air == null) emptyList() else listOf(AQI to air.aqi, "PM2.5" to air.pm25)
    val isEmpty: Boolean get() = temperature == NONE && details.all { it.second == NONE }
}

/** The name of the table field that has a swatch. */
const val AQI = "AQI"

/** "32 Fair" with its [band], and "8.4 µg/m³". */
data class AirCells(val aqi: String, val pm25: String, val band: AqiBand?)

data class TableRow(val date: LocalDate, val label: String, val day: Cells, val night: Cells, val hasPicture: Boolean = false) {
    val isEmpty: Boolean get() = day.isEmpty && night.isEmpty && !hasPicture
}

/**
 * Everything History shows for one period and source. [table] is newest first, and empty when nothing was recorded.
 * [waiting] means it is empty so far, but air rows or pictures can still come. [steps] are the picture viewer's, oldest
 * first. [difference] is the fifth tile while comparing.
 * [averages] is only for periods over 31 days.
 */
data class HistoryContent(
    val tiles: List<Tile>,
    val table: List<TableRow>,
    val sections: List<Section>,
    val waiting: Boolean,
    val difference: Difference? = null,
    val averages: Section? = null,
    val agreement: SourceAgreement? = null,
    val steps: List<Moment> = emptyList(),
) {
    /** Every section in its order on the page: [averages] and [agreement] follow the temperature. */
    val everySection: List<Section> =
        sections.flatMap { if (it.id == SectionId.TEMPERATURE) listOfNotNull(it, averages, agreement?.section) else listOf(it) }

    val pages: Int get() = maxOf(1, (table.size + TABLE_ROWS - 1) / TABLE_ROWS)

    fun page(index: Int): List<TableRow> = table.drop(index * TABLE_ROWS).take(TABLE_ROWS)

    /** The page that lists [date], or null when none does. */
    fun pageOf(date: LocalDate): Int? = table.indexOfFirst { it.date == date }.takeIf { it >= 0 }?.div(TABLE_ROWS)

    /** "Days 1–31 of 90". */
    fun pageLabel(index: Int): String {
        val first = index * TABLE_ROWS
        return "Days ${first + 1}–${first + page(index).size} of ${table.size}"
    }
}

/**
 * One city's loaded period, with what its calculations need to know about the city. [today] is the city's date.
 * [comparison] is set while a second city is chosen, also before its rows arrive.
 */
data class HistoryInput(
    val rows: HistoryRows,
    val source: SourceChoice,
    val unit: TemperatureUnit,
    val range: DateRange,
    val today: LocalDate,
    val lat: Double?,
    val comparison: Comparison? = null,
)

/** The readings and air rows by date, matching `group`, `value` and `airValue` in the website's history.js. */
internal class Grouped(rows: HistoryRows, private val source: SourceChoice) {
    constructor(readings: List<Reading>, source: SourceChoice) : this(HistoryRows(readings), source)

    private val byKey = rows.readings.associateBy { Triple(it.date, it.slot, it.provider) }
    private val airRows = (rows.weather.air as? Part.Ready)?.value?.rows.orEmpty()
    private val airByKey = airRows.associateBy { it.date to it.slot }
    private val pictures = (rows.weather.pictures as? Part.Ready)?.value?.rows.orEmpty()

    /** The dates with a picture, by day or night. */
    val pictured: Set<LocalDate> = pictures.map { it.date }.toSet()

    /** Every date from the newest to the oldest with a row, including empty ones between. Air rows and pictures count too. */
    val dates: List<LocalDate> = (rows.readings.map { it.date } + airRows.map { it.date } + pictured).let { all ->
        val oldest = all.minOrNull() ?: return@let emptyList()
        generateSequence(all.max()) { it.minusDays(1) }.takeWhile { it >= oldest }.toList()
    }

    fun reading(date: LocalDate, slot: Slot, field: (Reading) -> Double?): Double? {
        fun of(provider: Provider) = byKey[Triple(date, slot, provider)]?.let(field)
        val only = source.provider
        if (only != null) return of(only)
        val a = of(Provider.OPEN_METEO)
        val b = of(Provider.MET_NORWAY)
        return if (a != null && b != null) (a + b) / 2 else a ?: b
    }

    // Conditions can't be averaged: Average uses Open-Meteo's code, or MET Norway's when Open-Meteo has none.
    fun code(date: LocalDate, slot: Slot): String? {
        fun of(provider: Provider) = byKey[Triple(date, slot, provider)]?.weatherCode
        val only = source.provider
        return if (only != null) of(only) else of(Provider.OPEN_METEO) ?: of(Provider.MET_NORWAY)
    }

    /** Every day and night with a reading from any source or a picture, oldest first. A date's night comes before its day. */
    val steps: List<Moment> = (rows.readings.map { Moment(it.date, it.slot) } + pictures.map { Moment(it.date, it.slot) }).distinct()
        .sortedWith(compareBy({ it.date }, { it.slot == Slot.DAY }))

    fun air(date: LocalDate, slot: Slot, field: (AirReading) -> Double?): Double? = airByKey[date to slot]?.let(field)
}

/** Works out History, matching `renderStats` and `renderTable` in the website's history.js. */
fun historyContent(input: HistoryInput): HistoryContent {
    val group = Grouped(input.rows, input.source)
    val comparison = input.comparison
    val other = (comparison?.rows as? Part.Ready)?.let { Grouped(it.value, input.source) }
    val unit = input.unit
    val dates = group.dates
    val withAir = input.rows.weather.air.let { it is Part.Ready || it is Part.Failed }

    fun air(date: LocalDate, slot: Slot): AirCells {
        val aqi = group.air(date, slot, AirReading::aqi)
        val pm25 = Format.pm25(group.air(date, slot, AirReading::pm25))
        return AirCells(aqiText(aqi), if (pm25 == NONE) NONE else "$pm25 µg/m³", aqi?.let(AqiBand::of))
    }

    fun cells(date: LocalDate, slot: Slot) = Cells(
        temperature = Format.temperature(group.reading(date, slot, Reading::temperatureC), unit),
        feelsLike = Format.temperature(group.reading(date, slot, Reading::feelsLikeC), unit),
        humidity = Format.humidity(group.reading(date, slot, Reading::humidityPct)),
        wind = Format.wind(group.reading(date, slot, Reading::windSpeedMs), unit),
        precipitation = Format.precipitation(group.reading(date, slot, Reading::precipitationMm), unit),
        conditions = Conditions.label(group.code(date, slot)),
        air = if (withAir) air(date, slot) else null,
    )

    // Newest first, so sums add in the website's order and a tie keeps the newest date.
    fun temperatures(slot: Slot) = dates.mapNotNull { date -> group.reading(date, slot, Reading::temperatureC)?.let { date to it } }

    fun extreme(slot: Slot, label: String, best: Pair<LocalDate, Double>?) =
        Tile(slot, label, Format.temperature(best?.second, unit), best?.let { Format.day(it.first) })

    fun average(slot: Slot, label: String, values: List<Pair<LocalDate, Double>>) = Tile(
        slot, label,
        Format.temperature(if (values.isEmpty()) null else values.fold(0.0) { sum, value -> sum + value.second } / values.size, unit),
        if (values.isEmpty()) null else "${values.size} ${if (values.size == 1) "day" else "days"}",
    )

    val day = temperatures(Slot.DAY)
    val night = temperatures(Slot.NIGHT)
    val tiles = listOf(
        extreme(Slot.DAY, "Day high", day.maxByOrNull { it.second }),
        extreme(Slot.NIGHT, "Night low", night.minByOrNull { it.second }),
        average(Slot.DAY, "Day average", day),
        average(Slot.NIGHT, "Night average", night),
    )
    val sections = Sections(input, group, other)
    return HistoryContent(
        tiles = tiles,
        table = dates.map { TableRow(it, Format.day(it), cells(it, Slot.DAY), cells(it, Slot.NIGHT), it in group.pictured) },
        // The website shows none of this either while no date has a row.
        sections = if (dates.isEmpty()) emptyList() else sections.all(tiles),
        waiting = dates.isEmpty() && input.rows.weather.run { air is Part.Loading || pictures is Part.Loading },
        difference = if (dates.isEmpty() || comparison == null) null else difference(group, other, comparison.name, unit),
        averages = if (dates.isEmpty()) null else sections.averages(),
        agreement = if (dates.isEmpty()) null else sourceAgreement(input, dates),
        steps = group.steps,
    )
}
