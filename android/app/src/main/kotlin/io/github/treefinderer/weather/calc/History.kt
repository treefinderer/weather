package io.github.treefinderer.weather.calc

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
) {
    /** The fields an open table row adds, in order. */
    val details: List<Pair<String, String>>
        get() = listOf(
            "Feels like" to feelsLike, "Humidity" to humidity, "Wind" to wind,
            "Precipitation" to precipitation, "Conditions" to conditions,
        )
    val isEmpty: Boolean get() = temperature == NONE && details.all { it.second == NONE }
}

data class TableRow(val date: LocalDate, val label: String, val day: Cells, val night: Cells) {
    val isEmpty: Boolean get() = day.isEmpty && night.isEmpty
}

/** The temperature chart: dates oldest first, values in the user's unit, null where there is a gap. */
data class ChartData(
    val dates: List<LocalDate>,
    val day: List<Double?>,
    val night: List<Double?>,
    val summary: String,
)

/** Everything History shows for one period and source. [table] is newest first, and empty when there are no readings. */
data class HistoryContent(val tiles: List<Tile>, val table: List<TableRow>, val chart: ChartData) {
    val pages: Int get() = maxOf(1, (table.size + TABLE_ROWS - 1) / TABLE_ROWS)

    fun page(index: Int): List<TableRow> = table.drop(index * TABLE_ROWS).take(TABLE_ROWS)

    /** "Days 1–31 of 90". */
    fun pageLabel(index: Int): String {
        val first = index * TABLE_ROWS
        return "Days ${first + 1}–${first + page(index).size} of ${table.size}"
    }
}

/** Works out History for [readings], matching `group`, `value`, `renderStats` and `renderTable` in the website's history.js. */
fun historyContent(
    readings: List<Reading>,
    source: SourceChoice,
    unit: TemperatureUnit,
    range: DateRange,
): HistoryContent {
    val byKey = readings.associateBy { Triple(it.date, it.slot, it.provider) }
    val newest = readings.maxOfOrNull { it.date }
    val oldest = readings.minOfOrNull { it.date }
    val dates = if (newest == null || oldest == null) emptyList() else generateSequence(newest) { it.minusDays(1) }.takeWhile { it >= oldest }.toList()

    fun numeric(date: LocalDate, slot: Slot, field: (Reading) -> Double?): Double? {
        fun of(provider: Provider) = byKey[Triple(date, slot, provider)]?.let(field)
        if (source.provider != null) return of(source.provider)
        val a = of(Provider.OPEN_METEO)
        val b = of(Provider.MET_NORWAY)
        return if (a != null && b != null) (a + b) / 2 else a ?: b
    }

    // Conditions can't be averaged: Average uses Open-Meteo's code, or MET Norway's when Open-Meteo has none.
    fun code(date: LocalDate, slot: Slot): String? {
        fun of(provider: Provider) = byKey[Triple(date, slot, provider)]?.weatherCode
        return if (source.provider != null) of(source.provider) else of(Provider.OPEN_METEO) ?: of(Provider.MET_NORWAY)
    }

    fun cells(date: LocalDate, slot: Slot) = Cells(
        temperature = Format.temperature(numeric(date, slot, Reading::temperatureC), unit),
        feelsLike = Format.temperature(numeric(date, slot, Reading::feelsLikeC), unit),
        humidity = Format.humidity(numeric(date, slot, Reading::humidityPct)),
        wind = Format.wind(numeric(date, slot, Reading::windSpeedMs), unit),
        precipitation = Format.precipitation(numeric(date, slot, Reading::precipitationMm), unit),
        conditions = Conditions.label(code(date, slot)),
    )

    // Newest first, so sums add in the website's order and a tie keeps the newest date.
    fun temperatures(slot: Slot) = dates.mapNotNull { date -> numeric(date, slot, Reading::temperatureC)?.let { date to it } }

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

    val chartDates = dates.reversed()
    fun line(slot: Slot) = chartDates.map { Format.chartValue(numeric(it, slot, Reading::temperatureC), unit) }
    val dayLine = line(Slot.DAY)
    val nightLine = line(Slot.NIGHT)
    return HistoryContent(
        tiles = tiles,
        table = dates.map { TableRow(it, Format.day(it), cells(it, Slot.DAY), cells(it, Slot.NIGHT)) },
        chart = ChartData(chartDates, dayLine, nightLine, chartSummary(dayLine, nightLine, source, unit, range)),
    )
}

/** The sentence a screen reader hears for the chart. It rounds the chart's values again, as the website does. */
private fun chartSummary(
    day: List<Double?>,
    night: List<Double?>,
    source: SourceChoice,
    unit: TemperatureUnit,
    range: DateRange,
): String {
    fun spread(line: List<Double?>): String {
        val values = line.filterNotNull()
        if (values.isEmpty()) return "no readings"
        return Format.chartTemperature(values.min(), unit) + " to " + Format.chartTemperature(values.max(), unit)
    }
    return "Day and night temperature, ${Format.day(range.from)} to ${Format.day(range.to)}, ${source.label}. " +
        "Day ${spread(day)}, night ${spread(night)}."
}
