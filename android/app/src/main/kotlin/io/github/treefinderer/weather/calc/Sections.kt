package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.AirReading
import io.github.treefinderer.weather.model.DailyPrecipitation
import io.github.treefinderer.weather.model.DailySunshine
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.SeaReading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class SectionGroup(val title: String) {
    SUN_AND_AIR("Sun and air"),
    TEMPERATURE("Temperature"),
    RAIN_WIND_SEA("Rain, wind and sea"),
}

/** History's sections in their order. */
enum class SectionId(val title: String, val group: SectionGroup) {
    DAYLIGHT("Daylight", SectionGroup.SUN_AND_AIR),
    SUNSHINE("Sunshine", SectionGroup.SUN_AND_AIR),
    AIR("Air quality", SectionGroup.SUN_AND_AIR),
    UV_POLLEN("UV and pollen", SectionGroup.SUN_AND_AIR),
    TEMPERATURE("Day and night temperature", SectionGroup.TEMPERATURE),
    PRECIPITATION("Rain and snow", SectionGroup.RAIN_WIND_SEA),
    WIND("Wind", SectionGroup.RAIN_WIND_SEA),
    HUMIDITY("Humidity", SectionGroup.RAIN_WIND_SEA),
    SEA("Sea temperature", SectionGroup.RAIN_WIND_SEA),
}

/** One more number inside an open section. */
data class Fact(val label: String, val value: String, val note: String?)

/**
 * One section of History. Closed, it shows [key] and [captions]. Open, it adds [notes], [facts] and [chart], or [message]
 * where there is no chart. [failed] makes that message an error.
 */
data class Section(
    val id: SectionId,
    val key: String? = null,
    val band: AqiBand? = null,
    val captions: List<String> = emptyList(),
    val notes: List<String> = emptyList(),
    val facts: List<Fact> = emptyList(),
    val chart: Chart? = null,
    val message: String? = null,
    val loading: Boolean = false,
    val failed: Boolean = false,
)

/** "32 Fair". */
internal fun aqiText(aqi: Double?): String = if (aqi == null) NONE else "${Format.whole(aqi)} ${AqiBand.of(aqi).label}"

private const val NOT_RECORDED = "Not recorded"
private const val ADDED_AT_MIDNIGHT = "Each day's total is added just after midnight in the city."

/** A value with its date and slot. */
private data class Point(val value: Double, val date: LocalDate, val slot: Slot) {
    val at: String get() = "${Format.day(date)}, ${slot.label}"
}

// The first of equal values.
private fun List<Point>.highest() = maxByOrNull { it.value }
private fun List<Point>.lowest() = minByOrNull { it.value }

/** The lowest and the highest value as "2 to 6", or [empty] when there is none. */
private fun span(values: List<Double?>, empty: String, text: (Double) -> String): String =
    values.filterNotNull().let { if (it.isEmpty()) empty else "${text(it.min())} to ${text(it.max())}" }

/**
 * Every section this city and period has, matching the tiles, charts and messages of the website's history.js. The tile
 * for each kind of weather becomes its section's number and facts (docs/design/0029-android-parity.md).
 */
internal fun sections(group: Grouped, tiles: List<Tile>): List<Section> = Sections(group).run {
    listOfNotNull(
        daylight(), sunshine(), air(), uvAndPollen(), temperature(tiles), precipitation(),
        reading(SectionId.WIND), reading(SectionId.HUMIDITY), sea(),
    )
}

private class Sections(private val group: Grouped) {
    private val input = group.input
    private val unit = input.unit
    private val fahrenheit = unit == TemperatureUnit.F
    private val weather = input.rows.weather
    private val range = input.range
    private val period = "${Format.day(range.from)} to ${Format.day(range.to)}"

    /** The table's dates, oldest first. */
    private val dates = group.dates.reversed()

    /** Every date of the period, oldest first. */
    private val everyDate = generateSequence(range.from) { it.plusDays(1) }.takeWhile { it <= range.to }.toList()

    /** How many finished days the period has. */
    private val counted = (ChronoUnit.DAYS.between(range.from, minOf(range.to, input.today.minusDays(1))) + 1).coerceAtLeast(0)

    /** Every value newest first, Day before Night on a date, so the first of equal values is the one the website names. */
    private fun points(value: (LocalDate, Slot) -> Double?): List<Point> = group.dates.flatMap { date ->
        listOf(Slot.DAY, Slot.NIGHT).mapNotNull { slot -> value(date, slot)?.let { Point(it, date, slot) } }
    }

    private fun recorded(days: Int) = "$days of $counted days recorded"

    // --- Sun and air ---

    fun daylight(): Section? {
        val change = daylightChange(input.lat, range.to) ?: return null
        val hours = everyDate.map { daylight(input.lat, it)!! }
        // The later of equal days.
        val shortest = hours.lastIndexOf(hours.min())
        val longest = hours.lastIndexOf(hours.max())
        val differ = hours[shortest] != hours[longest]
        val texts = hours.map(Format::daylight)
        fun day(i: Int) = Format.day(everyDate[i])
        val today = Format.day(range.to)
        return Section(
            SectionId.DAYLIGHT,
            key = Format.daylight(change.hours),
            captions = listOf("$today${change.note}, ${change.change}"),
            notes = listOf(
                "$today: ${Format.daylight(change.hours)}${change.note}, ${change.change}." +
                    if (differ) " Shortest: ${day(shortest)}, ${texts[shortest]} · Longest: ${day(longest)}, ${texts[longest]}." else "",
            ),
            chart = Chart(
                everyDate,
                listOf(Plot(listOf(Series("Daylight", SeriesStyle.DAYLIGHT, hours, texts)), ticksFromZero(24.0, listOf(6.0)) { "${it.toInt()}h" })),
                "Daylight: " + if (differ) "shortest ${texts[shortest]} on ${day(shortest)}, longest ${texts[longest]} on ${day(longest)}." else "${texts[0]} every day.",
                marks = if (differ) listOf(Mark("Shortest day", shortest, highest = false), Mark("Longest day", longest, highest = true)) else emptyList(),
            ),
        )
    }

    fun sunshine(): Section? {
        val note = listOf(
            "Hours of bright sun each day, estimated by Open-Meteo. Not the same as daylight. A day's total is added just after midnight in the city.",
        )
        val part = weather.sunshine
        if (part !is Part.Ready) return waiting(SectionId.SUNSHINE, part, "Sunshine couldn't be loaded.")
        val list = daily(part.value, DailySunshine::date) { it.seconds }
        if (list.isEmpty()) return empty(SectionId.SUNSHINE, "No sunshine totals yet for this period. $ADDED_AT_MIDNIGHT", note)
        val total = Format.sunshine(list.fold(0.0) { sum, day -> sum + day.seconds!! })
        val sunniest = list.maxBy { it.seconds!! }
        val greyest = list.minBy { it.seconds!! }
        val same = sunniest.seconds == greyest.seconds
        fun hours(day: DailySunshine) = Format.sunshine(day.seconds!!)
        val byDate = list.associateBy { it.date }
        val values = everyDate.map { date -> byDate[date]?.seconds?.div(3600) }
        return Section(
            SectionId.SUNSHINE,
            key = total,
            captions = listOf("Sunshine total · ${recorded(list.size)}"),
            notes = note + "Sunshine is from Open-Meteo for every source.",
            facts = if (same) {
                listOf(Fact("Every day", hours(sunniest), "Same every recorded day"))
            } else {
                listOf(Fact("Sunniest day", hours(sunniest), Format.day(sunniest.date)), Fact("Greyest day", hours(greyest), Format.day(greyest.date)))
            },
            chart = Chart(
                everyDate,
                listOf(
                    Plot(
                        listOf(Series("Sunshine", SeriesStyle.SUNSHINE, values, everyDate.map { byDate[it]?.let(::hours) ?: NOT_RECORDED })),
                        ticksFromZero(maxOf(4.0, values.filterNotNull().max()), listOf(2.0, 4.0)) { "${plainNumber(it)}h" },
                    ),
                ),
                "Sunshine, $period. Total $total, ${recorded(list.size)}." + if (same) {
                    " Every recorded day ${hours(sunniest)}."
                } else {
                    " Sunniest ${Format.day(sunniest.date)}, ${hours(sunniest)}. Greyest ${Format.day(greyest.date)}, ${hours(greyest)}."
                },
            ),
        )
    }

    fun air(): Section? {
        val part = weather.air
        if (part !is Part.Ready) return waiting(SectionId.AIR, part, "Air quality couldn't be loaded.")
        val note = listOf("Air quality is from Open-Meteo for every source.")
        val peak = points { date, slot -> group.air(date, slot, AirReading::aqi) }.highest()
            ?: return empty(SectionId.AIR, "No air quality index recorded for this period.", note)
        fun line(slot: Slot) = dates.map { group.air(it, slot, AirReading::aqi) }
        fun series(slot: Slot, style: SeriesStyle) =
            line(slot).let { values -> Series(slot.label, style, values, values.map(::aqiText), values.map { it?.let(AqiBand::of) }) }
        return Section(
            SectionId.AIR,
            key = aqiText(peak.value),
            band = AqiBand.of(peak.value),
            captions = listOf("Peak · ${peak.at}"),
            notes = note,
            chart = Chart(
                dates,
                listOf(
                    Plot(
                        listOf(series(Slot.DAY, SeriesStyle.DAY), series(Slot.NIGHT, SeriesStyle.NIGHT)),
                        // On the edges of the bands.
                        ticksFromZero(maxOf(60.0, peak.value), listOf(20.0, 40.0, 100.0, 200.0, 500.0), text = ::plainNumber),
                        "European AQI",
                    ),
                ),
                "European AQI, $period. Day ${span(line(Slot.DAY), "not recorded", Format::whole)}, " +
                    "night ${span(line(Slot.NIGHT), "not recorded", Format::whole)}.",
            ),
        )
    }

    fun uvAndPollen(): Section? {
        val part = weather.air
        if (part is Part.Loading) return waiting(SectionId.UV_POLLEN, part, "")
        if (part !is Part.Ready || !part.value.hasUv) return null
        val uv = group.dates.mapNotNull { date -> group.air(date, Slot.DAY, AirReading::uv)?.let { Point(it, date, Slot.DAY) } }
        // Each type's higher value of a date.
        val pollen = Pollen.entries.map { type ->
            type to points { date, slot -> group.air(date, slot, type.of) }.groupBy { it.date }.mapValues { it.value.highest()!! }
        }.filter { (_, daily) -> daily.values.any { Pollen.counts(it.value) } }
        val peaks = pollen.map { (type, daily) -> type to daily.values.toList().highest()!! }
        val uvPeak = uv.highest()
        if (uvPeak == null && peaks.isEmpty()) return empty(SectionId.UV_POLLEN, "No UV or pollen recorded for this period.")

        fun amount(type: Pollen, peak: Point) = "${Format.grouped(peak.value)} · ${type.band(peak.value)}"
        val first = if (uvPeak == null) peaks.first() else null
        val others = if (uvPeak == null) peaks.drop(1) else peaks
        val uvByDate = uv.associate { it.date to it.value }
        val uvValues = dates.map { uvByDate[it] }
        val uvPlot = Plot(
            listOf(Series("UV (12pm)", SeriesStyle.UV, uvValues, uvValues.map { if (it == null) NONE else "${Format.whole(it)} ${uvBand(it)}" })),
            ticksFromZero(maxOf(6.0, uvPeak?.value ?: 0.0), listOf(2.0, 4.0, 10.0), text = ::plainNumber),
            "UV",
        )
        val pollenPlot = if (pollen.isEmpty()) null else Plot(
            pollen.map { (type, daily) ->
                val values = dates.map { daily[it]?.value }
                Series(
                    type.label, SeriesStyle.valueOf(type.name), values,
                    values.map { v -> if (v == null) NONE else "${Format.grouped(v)} grains/m³" + if (Pollen.counts(v)) " ${type.band(v)}" else "" },
                )
            },
            ticksFromZero(peaks.maxOf { it.second.value }, roundSteps(1.0)) { Format.grouped(it.toDouble()) },
            "Pollen, grains/m³",
        )
        return Section(
            SectionId.UV_POLLEN,
            key = if (uvPeak != null) "UV ${Format.whole(uvPeak.value)} · ${uvBand(uvPeak.value)}" else first!!.let { (type, peak) -> "${type.label} ${amount(type, peak)}" },
            captions = listOf("Peak · " + if (uvPeak != null) Format.day(uvPeak.date) else first!!.second.at) +
                others.map { (type, peak) -> "${type.label} ${amount(type, peak)}" },
            facts = others.map { (type, peak) -> Fact(type.label, amount(type, peak), peak.at) },
            chart = Chart(
                dates, listOfNotNull(uvPlot, pollenPlot),
                "UV and pollen, $period. " +
                    (if (uv.isEmpty()) "UV not recorded." else "UV at 12pm ${span(uvValues, "", Format::whole)}.") +
                    if (peaks.isEmpty()) "" else " Pollen peaks: " +
                        peaks.joinToString(", ") { (type, peak) -> "${type.label.lowercase()} ${Format.grouped(peak.value)} on ${Format.day(peak.date)}" } + ".",
            ),
        )
    }

    // --- Temperature ---

    fun temperature(tiles: List<Tile>): Section {
        fun texts(slot: Slot) = dates.map { Format.temperature(group.reading(it, slot, Reading::temperatureC), unit) }
        fun line(slot: Slot) = dates.map { Format.chartValue(group.reading(it, slot, Reading::temperatureC), unit) }
        val day = line(Slot.DAY)
        val night = line(Slot.NIGHT)
        // The sentence rounds the chart's values again, as the website does.
        fun spread(line: List<Double?>) = span(line, "no readings") { Format.chartTemperature(it, unit) }
        return Section(
            SectionId.TEMPERATURE,
            captions = listOf(tiles.take(2).joinToString(" · ") { "${it.label} ${it.value}" }),
            notes = if (input.source == SourceChoice.AVERAGE) listOf("Average of the sources available for each reading.") else emptyList(),
            chart = Chart(
                dates,
                listOf(
                    Plot(
                        // The values are the table's text, so chart and table always agree.
                        listOf(
                            Series(Slot.DAY.label, SeriesStyle.DAY, day, texts(Slot.DAY)),
                            Series(Slot.NIGHT.label, SeriesStyle.NIGHT, night, texts(Slot.NIGHT)),
                        ),
                        degrees((day + night).filterNotNull()),
                    ),
                ),
                "Day and night temperature, $period, ${input.source.label}. Day ${spread(day)}, night ${spread(night)}.",
            ),
        )
    }

    private fun degrees(values: List<Double>) = temperatureTicks(values).map { Tick(it.toDouble(), "$it°") }

    // --- Rain, wind and sea ---

    fun precipitation(): Section? {
        val part = weather.precipitation
        if (part !is Part.Ready) return waiting(SectionId.PRECIPITATION, part, "Rain and snow totals couldn't be loaded.")
        val note = listOf("Daily totals from Open-Meteo, for every source. A day's total is added just after midnight in the city.")
        val list = daily(part.value, DailyPrecipitation::date) { it.precipitationMm }
        if (list.isEmpty()) return empty(SectionId.PRECIPITATION, "No daily totals yet for this period. $ADDED_AT_MIDNIGHT", note)
        val total = Format.precipitation(list.fold(0.0) { sum, day -> sum + day.precipitationMm!! }, unit)
        val snow = list.fold(0.0) { sum, day -> sum + (day.snowCm ?: 0.0) }
        val snowText = if (snow >= 0.1) Format.snow(snow, unit) else null
        val wettest = list.filter { it.precipitationMm!! >= 0.1 }.maxByOrNull { it.precipitationMm!! }
        val dry = list.count { it.precipitationMm!! < 0.1 && (it.snowCm == null || it.snowCm < 0.1) }
        fun days(count: Int, word: String) = "$count $word ${if (count == 1) "day" else "days"}"

        val byDate = list.associateBy { it.date }
        fun line(name: String, style: SeriesStyle, value: (DailyPrecipitation) -> Double?, inch: Double, missing: String?, text: (Double) -> String): Series {
            val stored = everyDate.map { date -> byDate[date]?.let(value) }
            return Series(name, style, stored.map { it?.div(if (fahrenheit) inch else 1.0) }, stored.map { it?.let(text) ?: missing })
        }
        fun axis(series: Series, atLeast: Double) =
            ticksFromZero(maxOf(atLeast, series.values.filterNotNull().maxOrNull() ?: 0.0), roundSteps(if (fahrenheit) 0.05 else 0.5), text = ::plainNumber)
        val rain = line("Precipitation", SeriesStyle.PRECIPITATION, { it.precipitationMm }, 25.4, NOT_RECORDED) { Format.precipitation(it, unit) }
        // Like the website's tooltip, the readout has no snow line for a day without a value.
        val snowfall = line("Snowfall", SeriesStyle.SNOW, { it.snowCm }, 2.54, missing = null) { Format.snow(it, unit) }
        val snowy = list.any { it.snowCm != null && it.snowCm >= 0.1 }
        return Section(
            SectionId.PRECIPITATION,
            key = total,
            captions = listOfNotNull("Total precipitation · ${recorded(list.size)}", snowText?.let { "Snow $it" }),
            notes = note,
            facts = listOf(
                if (wettest == null) Fact("Wettest day", NONE, "No rain or snow") else Fact("Wettest day", Format.precipitation(wettest.precipitationMm, unit), Format.day(wettest.date)),
                Fact("Dry days", "$dry of ${list.size}", "Days with no rain or snow"),
            ),
            chart = Chart(
                everyDate,
                listOfNotNull(
                    Plot(listOf(rain), axis(rain, if (fahrenheit) 0.2 else 5.0), "Precipitation, ${if (fahrenheit) "in" else "mm"}"),
                    if (snowy) Plot(listOf(snowfall), axis(snowfall, if (fahrenheit) 1.0 else 2.0), "Snowfall, ${if (fahrenheit) "in" else "cm"}") else null,
                ),
                "Rain and snow, $period. Total $total over ${days(list.size, "recorded")}" +
                    (wettest?.let { ", wettest ${Format.day(it.date)} with ${Format.precipitation(it.precipitationMm, unit)}" } ?: "") +
                    (snowText?.let { ", snowfall $it" } ?: "") + ", ${days(dry, "dry")}.",
                bars = true,
            ),
        )
    }

    /** Wind and Humidity: one field of the readings. */
    fun reading(id: SectionId): Section {
        val wind = id == SectionId.WIND
        val field = if (wind) Reading::windSpeedMs else Reading::humidityPct
        val suffix = if (!wind) "%" else if (fahrenheit) " mph" else " km/h"
        fun text(value: Double?) = if (wind) Format.wind(value, unit) else Format.humidity(value)
        val points = points { date, slot -> group.reading(date, slot, field) }
        val high = points.highest() ?: return empty(id, "No ${id.title.lowercase()} readings for this source in this period.")
        val low = points.lowest()!!
        fun line(slot: Slot) = dates.map { group.reading(it, slot, field) }
        fun series(slot: Slot, style: SeriesStyle) = line(slot).let { metric ->
            Series(slot.label, style, metric.map { if (wind) Format.chartWind(it, unit) else Format.chartHumidity(it) }, metric.map(::text))
        }
        fun spread(name: String, slot: Slot) = spread(name, line(slot), suffix) { text(it).removeSuffix(suffix) }
        val lines = listOf(series(Slot.DAY, SeriesStyle.DAY), series(Slot.NIGHT, SeriesStyle.NIGHT))
        return Section(
            id,
            key = text(high.value),
            captions = listOf("${if (wind) "Windiest" else "Most humid"} · ${high.at}"),
            facts = if (wind) emptyList() else listOf(Fact("Driest", text(low.value), low.at)),
            chart = Chart(
                dates,
                listOf(
                    if (wind) {
                        Plot(lines, ticksFromZero(maxOf(5.0, lines.flatMap { it.values }.filterNotNull().max()), roundSteps(1.0), text = ::plainNumber), suffix.trim())
                    } else {
                        Plot(lines, ticksFromZero(100.0, listOf(20.0)) { "${plainNumber(it)}%" })
                    },
                ),
                "${id.title}, $period, ${input.source.label}. ${spread("Day", Slot.DAY)}, ${spread("night", Slot.NIGHT)}.",
            ),
        )
    }

    /** Null for an inland city, also while it isn't known yet. */
    fun sea(): Section? {
        val part = weather.sea
        if (part is Part.Failed) return waiting(SectionId.SEA, part, "Sea temperature couldn't be loaded.")
        if (part !is Part.Ready) return null
        val byKey = part.value.associateBy { it.date to it.slot }
        fun celsius(date: LocalDate, slot: Slot) = byKey[date to slot]?.let(SeaReading::temperatureC)
        val points = points(::celsius)
        val high = points.highest() ?: return null
        val low = points.lowest()!!
        fun line(slot: Slot) = dates.map { Format.chartValue(celsius(it, slot), unit) }
        fun series(slot: Slot, style: SeriesStyle) = line(slot).let { values ->
            Series(slot.label, style, values, values.map { if (it == null) NONE else Format.chartTemperature(it, unit) })
        }
        val suffix = "°${unit.name}"
        fun spread(name: String, slot: Slot) = spread(name, dates.map { celsius(it, slot) }, suffix) { Format.temperature(it, unit).removeSuffix(suffix) }
        // A steady sea looks steady: never less than 4°C or 7°F from top to bottom.
        val values = (line(Slot.DAY) + line(Slot.NIGHT)).filterNotNull()
        val least = if (fahrenheit) 7.0 else 4.0
        val margin = if (fahrenheit) 2 else 1
        var bottom = values.min() - margin
        var top = values.max() + margin
        if (top - bottom < least) {
            val middle = (bottom + top) / 2
            bottom = middle - least / 2
            top = middle + least / 2
        }
        return Section(
            SectionId.SEA,
            key = Format.temperature(high.value, unit),
            captions = listOf("High · ${high.at}"),
            notes = listOf("Sea temperature is from Open-Meteo Marine for every source."),
            facts = listOf(Fact("Low", Format.temperature(low.value, unit), low.at)),
            chart = Chart(
                dates,
                listOf(Plot(listOf(series(Slot.DAY, SeriesStyle.SEA_DAY), series(Slot.NIGHT, SeriesStyle.SEA_NIGHT)), degrees(listOf(bottom, top)))),
                "Sea temperature, ${Format.day(dates.first())} to ${Format.day(dates.last())}. ${spread("Day", Slot.DAY)}, ${spread("night", Slot.NIGHT)}.",
            ),
        )
    }

    // --- Shared ---

    /** A part that isn't there: null when the server doesn't offer it. */
    private fun waiting(id: SectionId, part: Part<*>, failure: String): Section? = when (part) {
        is Part.Loading -> Section(id, captions = listOf("Loading…"), loading = true)
        is Part.Failed -> Section(id, captions = listOf(failure), message = failure, failed = true)
        is Part.NotOffered, is Part.Ready -> null
    }

    private fun empty(id: SectionId, message: String, notes: List<String> = emptyList()) =
        Section(id, key = NONE, captions = listOf(message), message = message, notes = notes)

    /** The period's rows with a value, newest first. */
    private fun <T> daily(rows: List<T>, date: (T) -> LocalDate, value: (T) -> Double?): List<T> =
        rows.filter { value(it) != null && date(it) in range.from..range.to }.distinctBy(date).sortedByDescending(date)

    /** "Day 4 to 31 km/h", "Day 4 km/h" when both ends read the same, or "Day not recorded". */
    private fun spread(name: String, values: List<Double?>, suffix: String, number: (Double) -> String): String {
        val present = values.filterNotNull()
        if (present.isEmpty()) return "$name not recorded"
        val low = number(present.min())
        val high = number(present.max())
        return "$name ${if (low == high) low else "$low to $high"}$suffix"
    }
}
