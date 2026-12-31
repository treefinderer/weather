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
import io.github.treefinderer.weather.model.Weather
import java.math.BigDecimal
import java.time.LocalDate

enum class SectionGroup(val title: String) {
    SUN_AND_AIR("Sun and air"),
    TEMPERATURE("Temperature"),
    RAIN_WIND_SEA("Rain, wind and sea"),
    EXPLORE("Explore"),
}

/** History's sections in their order. */
enum class SectionId(val title: String, val group: SectionGroup) {
    DAYLIGHT("Daylight", SectionGroup.SUN_AND_AIR),
    SUNSHINE("Sunshine", SectionGroup.SUN_AND_AIR),
    AIR("Air quality", SectionGroup.SUN_AND_AIR),
    UV_POLLEN("UV and pollen", SectionGroup.SUN_AND_AIR),
    TEMPERATURE("Day and night temperature", SectionGroup.TEMPERATURE),
    PICTURES("Satellite pictures", SectionGroup.TEMPERATURE),
    AVERAGES("Averages", SectionGroup.TEMPERATURE),
    AGREEMENT("Source agreement", SectionGroup.TEMPERATURE),
    PRECIPITATION("Rain and snow", SectionGroup.RAIN_WIND_SEA),
    WIND("Wind", SectionGroup.RAIN_WIND_SEA),
    HUMIDITY("Humidity", SectionGroup.RAIN_WIND_SEA),
    SEA("Sea temperature", SectionGroup.RAIN_WIND_SEA),
    STORY("Week in a story", SectionGroup.EXPLORE),
    GOOD_DAYS("Good days", SectionGroup.EXPLORE),
    GAME("Which city was it?", SectionGroup.EXPLORE),
}

/** One more number inside an open section. */
data class Fact(val label: String, val value: String, val note: String?)

/**
 * One section of History. Closed, it shows [key] and [captions]. Open, it adds [notes], [facts] and [chart], or [message]
 * where there is no chart. [failed] makes that message an error. [compared] is the second city's total, for under the
 * main city's: "Oslo 12.3 mm · 5 of 6 days".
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
    val title: String = id.title,
    val compared: String? = null,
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
 * The sections a city and period have, matching the tiles, charts and messages of the website's history.js. The tile for
 * each kind of weather becomes its section's number and facts (docs/design/0029-android-parity.md). [other] is the second
 * city of a comparison, once its rows have arrived. Its lines are drawn on the main city's dates, and only on the charts
 * it has a value for.
 */
internal class Sections(private val input: HistoryInput, private val group: Grouped, private val other: Grouped?) {
    fun all(tiles: List<Tile>): List<Section> = listOfNotNull(
        daylight(), sunshine(), air(), uvAndPollen(), temperature(tiles), precipitation(),
        reading(SectionId.WIND), reading(SectionId.HUMIDITY), sea(),
    )

    private val unit = input.unit
    private val fahrenheit = unit == TemperatureUnit.F
    private val weather = input.rows.weather
    private val comparison = input.comparison
    private val otherWeather = (comparison?.rows as? Part.Ready)?.value?.weather ?: Weather()
    private val mainName = comparison?.mainName.orEmpty()
    private val otherName = comparison?.name.orEmpty()
    private val range = input.range
    private val period = "${Format.day(range.from)} to ${Format.day(range.to)}"

    /** The table's dates, oldest first. */
    private val dates = group.dates.reversed()

    /** Every date of the period, oldest first. */
    private val everyDate = range.dates

    /** How many finished days the period has. */
    private val counted = range.finishedDays(input.today)

    /** The same for the second city, whose day can be another. */
    private val otherCounted = comparison?.let { range.finishedDays(it.today) } ?: 0

    /** Every value newest first, Day before Night on a date, so the first of equal values is the one the website names. */
    private fun points(value: (LocalDate, Slot) -> Double?): List<Point> = group.dates.flatMap { date ->
        listOf(Slot.DAY, Slot.NIGHT).mapNotNull { slot -> value(date, slot)?.let { Point(it, date, slot) } }
    }

    private fun recorded(days: Int) = "$days of $counted days recorded"

    private fun comparedTotal(total: String, days: Int) = "$otherName $total · $days of $otherCounted days"

    /** One city's Day or Night line. */
    private class Line(val values: List<Double?>, val texts: List<String>, val bands: List<AqiBand?>? = null)

    /**
     * The plots of a Day and Night chart. Once the second city has a value, Day and Night get a plot each with the same
     * axis, both with the main city's line first. [label] says what the axis measures.
     */
    private fun dayAndNight(label: String?, axis: (List<Double>) -> List<Tick>, line: (Grouped, Slot) -> Line): List<Plot> {
        fun style(slot: Slot) = if (slot == Slot.DAY) SeriesStyle.DAY else SeriesStyle.NIGHT
        val main = Slot.entries.map { line(group, it) }
        val second = other?.let { city -> Slot.entries.map { line(city, it) } }?.takeIf { lines -> lines.any { it.values.any { value -> value != null } } }
        val ticks = axis((main + second.orEmpty()).flatMap { it.values }.filterNotNull())
        if (second == null) return listOf(Plot(Slot.entries.zip(main) { slot, city -> Series(slot.label, style(slot), city.values, city.texts, city.bands) }, ticks, label))
        return Slot.entries.mapIndexed { i, slot ->
            fun series(name: String, city: Line, compared: Boolean) =
                Series("$name · ${slot.label}", style(slot), city.values, city.texts, city.bands, compared)
            Plot(listOf(series(mainName, main[i], false), series(otherName, second[i], true)), ticks, listOfNotNull(slot.label, label).joinToString(", "))
        }
    }

    private val List<Plot>.compare: Boolean get() = any { plot -> plot.series.any { it.compared } }

    /** " Oslo: day 10°C to 18°C, night no readings." for the end of a spoken sentence, or nothing. */
    private fun List<Plot>.comparedSpread(text: (Double) -> String): String =
        if (!compare) "" else map { plot -> span(plot.series.single { it.compared }.values, "no readings", text) }.let { (day, night) -> " $otherName: day $day, night $night." }

    // --- Sun and air ---

    fun daylight(): Section? {
        val change = daylightChange(input.lat, range.to) ?: return null
        fun day(i: Int) = Format.day(everyDate[i])
        class Hours(lat: Double?) {
            val hours = everyDate.map { daylight(lat, it)!! }
            val texts = hours.map(Format::daylight)
            // The later of equal days.
            val shortest = hours.lastIndexOf(hours.min())
            val longest = hours.lastIndexOf(hours.max())
            val differ = hours[shortest] != hours[longest]
            val spoken = if (differ) "shortest ${texts[shortest]} on ${day(shortest)}, longest ${texts[longest]} on ${day(longest)}." else "${texts[0]} every day."
        }
        fun sentence(change: DaylightChange) = "${Format.daylight(change.hours)}${change.note}, ${change.change}."
        val main = Hours(input.lat)
        val (shortest, longest) = main.shortest to main.longest
        // Worked out from the latitude, so it doesn't wait for the second city's rows.
        val otherChange = comparison?.let { daylightChange(it.lat, range.to) }
        val second = if (otherChange == null) null else Hours(comparison.lat)
        val today = Format.day(range.to)
        return Section(
            SectionId.DAYLIGHT,
            key = Format.daylight(change.hours),
            captions = listOf("$today${change.note}, ${change.change}"),
            notes = listOf(
                "$today: ${sentence(change)}" +
                    (if (main.differ) " Shortest: ${day(shortest)}, ${main.texts[shortest]} · Longest: ${day(longest)}, ${main.texts[longest]}." else "") +
                    if (otherChange == null) "" else " $otherName: ${sentence(otherChange)}",
            ),
            chart = Chart(
                everyDate,
                listOf(
                    Plot(
                        listOfNotNull(
                            Series(if (second == null) "Daylight" else "$mainName · Daylight", SeriesStyle.DAYLIGHT, main.hours, main.texts),
                            second?.let { Series("$otherName · Daylight", SeriesStyle.DAYLIGHT, it.hours, it.texts, compared = true) },
                        ),
                        ticksFromZero(24.0, listOf(6.0)) { "${it.toInt()}h" },
                    ),
                ),
                "Daylight: ${main.spoken}" + if (second == null) "" else " $otherName: ${second.spoken}",
                marks = if (main.differ) listOf(Mark("Shortest day", shortest, highest = false), Mark("Longest day", longest, highest = true)) else emptyList(),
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
        fun total(days: List<DailySunshine>) = Format.sunshine(days.fold(0.0) { sum, day -> sum + day.seconds!! })
        val total = total(list)
        val otherList = daily((otherWeather.sunshine as? Part.Ready)?.value.orEmpty(), DailySunshine::date) { it.seconds }
        val sunniest = list.maxBy { it.seconds!! }
        val greyest = list.minBy { it.seconds!! }
        val same = sunniest.seconds == greyest.seconds
        fun hours(day: DailySunshine) = Format.sunshine(day.seconds!!)
        fun series(name: String, days: List<DailySunshine>, compared: Boolean = false): Series {
            val byDate = days.associateBy { it.date }
            return Series(
                name, SeriesStyle.SUNSHINE, everyDate.map { byDate[it]?.seconds?.div(3600) },
                everyDate.map { byDate[it]?.let(::hours) ?: NOT_RECORDED }, compared = compared,
            )
        }
        val lines = if (otherList.isEmpty()) listOf(series("Sunshine", list)) else {
            listOf(series("$mainName · Sunshine", list), series("$otherName · Sunshine", otherList, compared = true))
        }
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
                    Plot(lines, ticksFromZero(maxOf(4.0, lines.flatMap { it.values }.filterNotNull().max()), listOf(2.0, 4.0)) { "${plainNumber(it)}h" }),
                ),
                "Sunshine, $period. Total $total, ${recorded(list.size)}." + (if (same) {
                    " Every recorded day ${hours(sunniest)}."
                } else {
                    " Sunniest ${Format.day(sunniest.date)}, ${hours(sunniest)}. Greyest ${Format.day(greyest.date)}, ${hours(greyest)}."
                }) + if (otherList.isEmpty()) "" else " $otherName: total ${total(otherList)}, ${otherList.size} of $otherCounted days recorded.",
            ),
            compared = if (otherList.isEmpty()) null else comparedTotal(total(otherList), otherList.size),
        )
    }

    fun air(): Section? {
        val part = weather.air
        if (part !is Part.Ready) return waiting(SectionId.AIR, part, "Air quality couldn't be loaded.")
        val note = listOf("Air quality is from Open-Meteo for every source.")
        val peak = points { date, slot -> group.air(date, slot, AirReading::aqi) }.highest()
            ?: return empty(SectionId.AIR, "No air quality index recorded for this period.", note)
        fun line(city: Grouped, slot: Slot) = dates.map { city.air(it, slot, AirReading::aqi) }
        // On the edges of the bands.
        fun axis(values: List<Double>) = ticksFromZero(maxOf(60.0, values.max()), listOf(20.0, 40.0, 100.0, 200.0, 500.0), text = ::plainNumber)
        val plots = dayAndNight("European AQI", ::axis) { city, slot ->
            line(city, slot).let { values -> Line(values, values.map(::aqiText), values.map { it?.let(AqiBand::of) }) }
        }
        return Section(
            SectionId.AIR,
            key = aqiText(peak.value),
            band = AqiBand.of(peak.value),
            captions = listOf("Peak · ${peak.at}"),
            notes = note,
            chart = Chart(
                dates,
                plots,
                "European AQI, $period. Day ${span(line(group, Slot.DAY), "not recorded", Format::whole)}, " +
                    "night ${span(line(group, Slot.NIGHT), "not recorded", Format::whole)}." + plots.comparedSpread(Format::whole),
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
        val otherUv = other?.let { city -> dates.map { city.air(it, Slot.DAY, AirReading::uv) } }?.takeIf { line -> line.any { it != null } }
        fun uvSeries(name: String, values: List<Double?>, compared: Boolean = false) =
            Series(name, SeriesStyle.UV, values, values.map { if (it == null) NONE else "${Format.whole(it)} ${uvBand(it)}" }, compared = compared)
        val uvPlot = Plot(
            if (otherUv == null) listOf(uvSeries("UV (12pm)", uvValues)) else {
                listOf(uvSeries("$mainName · UV (12pm)", uvValues), uvSeries("$otherName · UV (12pm)", otherUv, compared = true))
            },
            ticksFromZero(maxOf(6.0, (uvValues + otherUv.orEmpty()).filterNotNull().maxOrNull() ?: 0.0), listOf(2.0, 4.0, 10.0), text = ::plainNumber),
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
                    (if (otherUv == null) "" else " $otherName: UV at 12pm ${span(otherUv, "", Format::whole)}.") +
                    if (peaks.isEmpty()) "" else " Pollen peaks: " +
                        peaks.joinToString(", ") { (type, peak) -> "${type.label.lowercase()} ${Format.grouped(peak.value)} on ${Format.day(peak.date)}" } + ".",
            ),
        )
    }

    // --- Temperature ---

    fun temperature(tiles: List<Tile>): Section {
        fun line(city: Grouped, slot: Slot) = dates.map { Format.chartValue(city.reading(it, slot, Reading::temperatureC), unit) }
        val plots = dayAndNight(null, ::degrees) { city, slot ->
            // The values are the table's text, so chart and table always agree.
            Line(line(city, slot), dates.map { Format.temperature(city.reading(it, slot, Reading::temperatureC), unit) })
        }
        return Section(
            SectionId.TEMPERATURE,
            captions = listOf(tiles.take(2).joinToString(" · ") { "${it.label} ${it.value}" }),
            notes = if (input.source == SourceChoice.AVERAGE) listOf("Average of the sources available for each reading.") else emptyList(),
            chart = Chart(
                dates,
                plots,
                "Day and night temperature, $period, ${input.source.label}. Day ${spread(line(group, Slot.DAY))}, night ${spread(line(group, Slot.NIGHT))}." +
                    plots.comparedSpread { Format.chartTemperature(it, unit) },
            ),
        )
    }

    /** Null for a period of at most 31 days. The website compares no averages. */
    fun averages(): Section? {
        val buckets = Buckets.of(range) ?: return null
        val name = if (buckets.weekly) "Weekly" else "Monthly"
        // Averaged in °C and oldest first, as the website adds them up.
        fun line(slot: Slot) = buckets.list.map { bucket ->
            val values = bucket.dates.mapNotNull { group.reading(it, slot, Reading::temperatureC) }
            if (values.isEmpty()) null else Format.chartValue(values.fold(0.0) { sum, value -> sum + value } / values.size, unit)
        }
        fun series(slot: Slot, style: SeriesStyle) = line(slot).let { values ->
            Series(slot.label, style, values, values.map { if (it == null) NONE else "${plainNumber(BigDecimal.valueOf(it))}°${unit.name}" })
        }
        val lines = listOf(series(Slot.DAY, SeriesStyle.DAY), series(Slot.NIGHT, SeriesStyle.NIGHT))
        return Section(
            SectionId.AVERAGES,
            title = "$name averages",
            captions = listOf("Day and night temperature"),
            chart = Chart(
                buckets.list.map { it.start },
                listOf(Plot(lines, degrees(lines.flatMap { it.values }.filterNotNull()))),
                "$name average temperature, $period, ${input.source.label}. Day ${spread(lines[0].values)}, night ${spread(lines[1].values)}.",
                labels = buckets.list.map { it.label },
                alwaysMarkers = true,
            ),
        )
    }

    // The sentence rounds the chart's values again, as the website does.
    private fun spread(line: List<Double?>) = span(line, "no readings") { Format.chartTemperature(it, unit) }

    private fun degrees(values: List<Double>) = temperatureTicks(values).map { Tick(it.toDouble(), "$it°") }

    // --- Rain, wind and sea ---

    fun precipitation(): Section? {
        val part = weather.precipitation
        if (part !is Part.Ready) return waiting(SectionId.PRECIPITATION, part, "Rain and snow totals couldn't be loaded.")
        val note = listOf("Daily totals from Open-Meteo, for every source. A day's total is added just after midnight in the city.")
        val list = daily(part.value, DailyPrecipitation::date) { it.precipitationMm }
        if (list.isEmpty()) return empty(SectionId.PRECIPITATION, "No daily totals yet for this period. $ADDED_AT_MIDNIGHT", note)
        fun days(count: Int, word: String) = "$count $word ${if (count == 1) "day" else "days"}"

        /** One city's days with a total, newest first. */
        class Days(val rows: List<DailyPrecipitation>, val compared: Boolean = false) {
            val total = Format.precipitation(rows.fold(0.0) { sum, day -> sum + day.precipitationMm!! }, unit)
            val snowText = rows.fold(0.0) { sum, day -> sum + (day.snowCm ?: 0.0) }.let { if (it >= 0.1) Format.snow(it, unit) else null }
            val wettest = rows.filter { it.precipitationMm!! >= 0.1 }.maxByOrNull { it.precipitationMm!! }
            val dry = rows.count { it.precipitationMm!! < 0.1 && (it.snowCm == null || it.snowCm < 0.1) }
            val snowy = rows.any { it.snowCm != null && it.snowCm >= 0.1 }
            val spoken = "$total over ${days(rows.size, "recorded")}" +
                (wettest?.let { ", wettest ${Format.day(it.date)} with ${Format.precipitation(it.precipitationMm, unit)}" } ?: "") +
                (snowText?.let { ", snowfall $it" } ?: "") + ", ${days(dry, "dry")}."
            private val byDate = rows.associateBy { it.date }

            fun line(name: String, style: SeriesStyle, value: (DailyPrecipitation) -> Double?, inch: Double, missing: String?, text: (Double) -> String): Series {
                val stored = everyDate.map { date -> byDate[date]?.let(value) }
                return Series(name, style, stored.map { it?.div(if (fahrenheit) inch else 1.0) }, stored.map { it?.let(text) ?: missing }, compared = compared)
            }

            // The names get the city's in front while comparing.
            fun rain(city: String) = line("${city}Precipitation", SeriesStyle.PRECIPITATION, { it.precipitationMm }, 25.4, NOT_RECORDED) { Format.precipitation(it, unit) }

            // Like the website's tooltip, the readout has no snow line for a day without a value.
            fun snow(city: String) = line("${city}Snowfall", SeriesStyle.SNOW, { it.snowCm }, 2.54, missing = null) { Format.snow(it, unit) }
        }
        val main = Days(list)
        val wettest = main.wettest
        val second = daily((otherWeather.precipitation as? Part.Ready)?.value.orEmpty(), DailyPrecipitation::date) { it.precipitationMm }
            .let { if (it.isEmpty()) null else Days(it, compared = true) }
        val cities = listOfNotNull(main to if (second == null) "" else "$mainName · ", second?.let { it to "$otherName · " })

        /** A plot for each city, all with the same axis, which reaches at least to [atLeast]. */
        fun plots(bars: List<Series>, atLeast: Double, measure: String): List<Plot> {
            val ticks = ticksFromZero(maxOf(atLeast, bars.flatMap { it.values }.filterNotNull().maxOrNull() ?: 0.0), roundSteps(if (fahrenheit) 0.05 else 0.5), text = ::plainNumber)
            return bars.map { Plot(listOf(it), ticks, "${it.name}, ${if (fahrenheit) "in" else measure}") }
        }
        return Section(
            SectionId.PRECIPITATION,
            key = main.total,
            captions = listOfNotNull("Total precipitation · ${recorded(list.size)}", main.snowText?.let { "Snow $it" }),
            notes = note,
            facts = listOf(
                if (wettest == null) Fact("Wettest day", NONE, "No rain or snow") else Fact("Wettest day", Format.precipitation(wettest.precipitationMm, unit), Format.day(wettest.date)),
                Fact("Dry days", "${main.dry} of ${list.size}", "Days with no rain or snow"),
            ),
            chart = Chart(
                everyDate,
                plots(cities.map { (days, city) -> days.rain(city) }, if (fahrenheit) 0.2 else 5.0, "mm") +
                    plots(cities.filter { it.first.snowy }.map { (days, city) -> days.snow(city) }, if (fahrenheit) 1.0 else 2.0, "cm"),
                "Rain and snow, $period. Total ${main.spoken}" + if (second == null) "" else " $otherName: total ${second.spoken}",
                bars = true,
            ),
            compared = second?.let { comparedTotal(it.total, it.rows.size) },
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
        fun line(city: Grouped, slot: Slot) = dates.map { city.reading(it, slot, field) }
        fun spread(city: Grouped, name: String, slot: Slot) = spread(name, line(city, slot), suffix) { text(it).removeSuffix(suffix) }
        fun axis(values: List<Double>) =
            if (wind) ticksFromZero(maxOf(5.0, values.max()), roundSteps(1.0), text = ::plainNumber) else ticksFromZero(100.0, listOf(20.0)) { "${plainNumber(it)}%" }
        val plots = dayAndNight(if (wind) suffix.trim() else null, ::axis) { city, slot ->
            line(city, slot).let { metric -> Line(metric.map { if (wind) Format.chartWind(it, unit) else Format.chartHumidity(it) }, metric.map(::text)) }
        }
        return Section(
            id,
            key = text(high.value),
            captions = listOf("${if (wind) "Windiest" else "Most humid"} · ${high.at}"),
            facts = if (wind) emptyList() else listOf(Fact("Driest", text(low.value), low.at)),
            chart = Chart(
                dates,
                plots,
                "${id.title}, $period, ${input.source.label}. ${spread(group, "Day", Slot.DAY)}, ${spread(group, "night", Slot.NIGHT)}." +
                    if (plots.compare) " $otherName: ${spread(other!!, "day", Slot.DAY)}, ${spread(other, "night", Slot.NIGHT)}." else "",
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
