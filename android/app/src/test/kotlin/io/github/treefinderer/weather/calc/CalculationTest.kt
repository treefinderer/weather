package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.Samples
import io.github.treefinderer.weather.model.AirPeriod
import io.github.treefinderer.weather.model.AirReading
import io.github.treefinderer.weather.model.DailyPrecipitation
import io.github.treefinderer.weather.model.DailySunshine
import io.github.treefinderer.weather.model.HistoryRows
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.SeaReading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.model.Weather
import io.github.treefinderer.weather.ui.readoutDescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.util.Locale

/** The rules the shared fixture doesn't cover. */
class CalculationTest {
    private val today = LocalDate.of(2026, 12, 29)
    private val c = TemperatureUnit.C
    private val f = TemperatureUnit.F

    private fun content(
        range: DateRange,
        readings: List<Reading> = Samples.readings(range.from, range.to),
        weather: Weather = Weather(),
        source: SourceChoice = SourceChoice.AVERAGE,
        unit: TemperatureUnit = c,
        lat: Double? = 59.91,
    ) = historyContent(HistoryInput(HistoryRows(readings, weather), source, unit, range, today, lat))

    private val week = Period.WEEK.endingOn(today)
    private fun HistoryContent.section(id: SectionId) = sections.find { it.id == id }
    private fun Chart.top(plot: Int = 0) = plots[plot].axis.last().value

    @Test
    fun `halves round up and zero has no minus sign`() {
        assertEquals(listOf("3°C", "-2°C", "0°C", "0°C"), listOf(2.5, -2.5, -0.5, -0.2).map { Format.temperature(it, c) })
        assertEquals("0.0", Format.chartValue(-0.04, c).toString())
    }

    @Test
    fun `precipitation drops a trailing zero, and inches round the exact value`() {
        assertEquals(listOf("0.4 mm", "3 mm", "0 mm", "20 mm"), listOf(0.4, 3.0, 0.0, 20.0).map { Format.precipitation(it, c) })
        assertEquals(listOf("0.14 in", "0.00 in"), listOf(3.683, 0.0).map { Format.precipitation(it, f) })
    }

    @Test
    fun `missing values are a dash`() {
        assertEquals(
            List(4) { NONE },
            listOf(Format.temperature(null, c), Format.wind(null, f), Format.precipitation(null, c), Format.humidity(null)),
        )
    }

    @Test
    fun `dates are in English whatever the phone's language`() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.FRANCE)
            assertEquals("Oct 4", Format.day(LocalDate.of(2026, 10, 4)))
            assertEquals("0.4 mm", Format.precipitation(0.4, c))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun `condition codes`() {
        assertEquals(listOf("Fog", "Drizzle", "Thunderstorm", NONE, NONE, NONE), listOf("45", "55", "99", "10", "nonsense", null).map(Conditions::label))
        assertEquals("Mostly clear", Conditions.label("fair_polartwilight"))
        assertEquals("Thunderstorm", Conditions.label("heavysnowshowersandthunder_night"))
    }

    @Test
    fun `an unknown or missing time zone means UTC`() {
        val lateUtc = Instant.parse("2026-12-29T23:30:00Z")
        assertEquals(today.plusDays(1), todayIn("Europe/Oslo", lateUtc))
        assertEquals(listOf(today, today, today), listOf("Mars/Olympus", null, "").map { todayIn(it, lateUtc) })
    }

    @Test
    fun `periods include today`() {
        val from = Period.entries.map { it.endingOn(today).from.toString() }
        assertEquals(listOf("2026-12-23", "2026-11-30", "2026-10-01", "2025-12-30"), from)
    }

    @Test
    fun `a city without readings has no headline and an empty history`() {
        assertNull(headline(emptyList(), c))
        val shown = content(Period.MONTH.endingOn(today), emptyList())
        assertTrue(shown.table.isEmpty())
        assertEquals(1, shown.pages)
        assertEquals(List(4) { NONE to null }, shown.tiles.map { it.value to it.caption })
        assertTrue(shown.sections.isEmpty())
        assertTrue("air rows can still come", shown.waiting)
        assertTrue("and so can pictures", content(week, emptyList(), Weather(air = Part.Failed)).waiting)
        assertFalse(content(week, emptyList(), Weather(air = Part.Failed, pictures = Part.Failed)).waiting)
    }

    @Test
    fun `90 days make three table pages`() {
        val shown = content(Period.QUARTER.endingOn(today))
        assertEquals(3, shown.pages)
        assertEquals(listOf(31, 31, 28), (0..2).map { shown.page(it).size })
        assertEquals(listOf("Days 1–31 of 90", "Days 32–62 of 90", "Days 63–90 of 90"), (0..2).map(shown::pageLabel))
        assertEquals("Dec 29", shown.page(0).first().label)
        assertEquals("Oct 1", shown.page(2).last().label)
    }

    @Test
    fun `12 months list every date, gaps included`() {
        val shown = content(Period.YEAR.endingOn(today))
        assertEquals(365, shown.table.size)
        assertEquals(12, shown.pages)
        // Three dates a month have no readings.
        assertEquals(36, shown.table.count { it.isEmpty })
        assertEquals("329 days", shown.tiles[2].caption)
        assertEquals(36, shown.section(SectionId.TEMPERATURE)!!.chart!!.series[0].values.count { it == null })
    }

    @Test
    fun `the table lists dates only the other source has`() {
        val rows = listOf(
            Reading(Provider.OPEN_METEO, Slot.DAY, today, temperatureC = 1.0),
            Reading(Provider.MET_NORWAY, Slot.DAY, today.minusDays(2), temperatureC = 2.0),
        )
        val shown = content(week, rows, source = SourceChoice.OPEN_METEO)
        assertEquals(listOf("1°C", NONE, NONE), shown.table.map { it.day.temperature })
        assertEquals("1 day", shown.tiles[2].caption)
    }

    @Test
    fun `gridlines are 4 to 6 round numbers around the values`() {
        assertEquals(listOf(-10, -5, 0, 5), temperatureTicks(listOf(-9.4, 4.2)))
        assertEquals(listOf(0, 1, 2, 3, 4), temperatureTicks(listOf(2.0)))
        listOf(listOf(0.0, 0.3), listOf(-31.0, 38.0), listOf(-40.0, 112.0), listOf(14.9, 15.1), listOf(-3.0, 26.0)).forEach { values ->
            val ticks = temperatureTicks(values)
            assertTrue("$values: $ticks", ticks.size in 4..6 && ticks.first() <= values.min() && ticks.last() >= values.max())
        }
    }

    @Test
    fun `date labels keep the first and last and never touch`() {
        val x = { i: Int -> i * 10f }
        val roomy = dateLabels(List(31) { 30f }, x, 300f, 16f)
        assertEquals(0, roomy.first().index)
        assertEquals(DateLabel(30, 270f), roomy.last())
        assertTrue(roomy.size > 3 && roomy.zipWithNext().all { (a, b) -> b.left - a.left >= 46f })
        assertEquals(listOf(0, 30), dateLabels(List(31) { 110f }, x, 300f, 16f).map { it.index })
        assertEquals(1, dateLabels(listOf(30f), x, 300f, 16f).size)
        // Never on top of each other.
        assertEquals(listOf(DateLabel(30, 150f)), dateLabels(List(31) { 150f }, x, 300f, 16f))
    }

    // --- Sections (spec 0029) ---

    @Test
    fun `sections come in the brief's order`() {
        val shown = content(week, weather = Samples.weather(week.from, week.to))
        // The picture viewer, averages, for longer periods, source agreement and Explore are apart from the others.
        val apart = setOf(SectionId.PICTURES, SectionId.AVERAGES, SectionId.AGREEMENT, SectionId.STORY, SectionId.GOOD_DAYS, SectionId.GAME)
        assertEquals(SectionId.entries - apart, shown.sections.map { it.id })
        assertEquals(SectionId.entries.sortedBy { it.group }, SectionId.entries.toList())
    }

    @Test
    fun `a part that is late, failed or not offered leaves the others alone`() {
        val all = Samples.weather(week.from, week.to)
        fun shown(part: Part<Nothing>) = content(week, weather = Weather(part, part, part, part))

        val waiting = shown(Part.Loading)
        assertEquals(listOf(SectionId.SUNSHINE, SectionId.AIR, SectionId.UV_POLLEN, SectionId.PRECIPITATION), waiting.sections.filter { it.loading }.map { it.id })
        assertNull("the coast isn't known yet", waiting.section(SectionId.SEA))
        assertNull(waiting.table[0].day.air)

        val failed = shown(Part.Failed)
        assertEquals(
            mapOf(
                SectionId.SUNSHINE to "Sunshine couldn't be loaded.", SectionId.AIR to "Air quality couldn't be loaded.",
                SectionId.PRECIPITATION to "Rain and snow totals couldn't be loaded.", SectionId.SEA to "Sea temperature couldn't be loaded.",
            ),
            failed.sections.filter { it.failed }.associate { it.id to it.message },
        )
        assertNull(failed.section(SectionId.UV_POLLEN))
        assertEquals(NONE to NONE, failed.table[0].day.air!!.let { it.aqi to it.pm25 })

        val none = shown(Part.NotOffered)
        assertEquals(listOf(SectionId.DAYLIGHT, SectionId.TEMPERATURE, SectionId.WIND, SectionId.HUMIDITY), none.sections.map { it.id })
        assertNull(none.table[0].day.air)

        val one = content(week, weather = all.copy(sunshine = Part.Failed))
        assertEquals(listOf(SectionId.SUNSHINE), one.sections.filter { it.failed }.map { it.id })
        assertTrue(one.sections.filter { it.id != SectionId.SUNSHINE }.all { it.chart != null })
        assertNull(content(week, lat = null).section(SectionId.DAYLIGHT))
        val old = Part.Ready(AirPeriod(listOf(AirReading(Slot.DAY, today, 30.0, 3.0, null, null, null, null)), hasUv = false))
        assertNull("a server without the UV fields", content(week, weather = all.copy(air = old)).section(SectionId.UV_POLLEN))
    }

    @Test
    fun `a date with only an air row is listed and opens`() {
        val air = Part.Ready(AirPeriod(listOf(AirReading(Slot.NIGHT, today.minusDays(4), 101.0, 60.04, null, null, null, null))))
        val shown = content(week, Samples.readings(today, today), Weather(air = air))
        assertEquals(5, shown.table.size)
        assertEquals(listOf(false, true, true, true, false), shown.table.map { it.isEmpty })
        val row = shown.table.last()
        assertEquals(listOf(NONE, NONE, "101 Extremely poor", "60.0 µg/m³"), listOf(row.day.temperature, row.night.temperature, row.night.air?.aqi, row.night.air?.pm25))
        assertEquals("AQI" to "101 Extremely poor", row.night.details[5])
    }

    @Test
    fun `bands turn at the website's limits, after rounding`() {
        fun aqi(vararg values: Double) = values.map { AqiBand.of(it).label }
        assertEquals(listOf("Good", "Fair", "Fair", "Moderate", "Poor", "Very poor", "Extremely poor"), aqi(20.4, 20.5, 40.0, 41.0, 61.0, 100.4, 100.5))
        assertEquals(listOf("Low", "Moderate", "High", "Very high", "Extreme"), listOf(2.4, 2.5, 6.0, 10.4, 10.5).map(::uvBand))
        assertEquals(listOf("Low", "Moderate", "High", "Very high"), listOf(14.0, 15.0, 90.0, 1500.0).map(Pollen.BIRCH::band))
        assertEquals(listOf("Low", "Moderate", "High", "Very high"), listOf(4.0, 5.0, 20.0, 200.0).map(Pollen.GRASS::band))
        assertEquals(listOf(false, true, false), listOf(0.4, 0.5, null).map(Pollen::counts))
    }

    @Test
    fun `rain and snow have their own plots, and none for snow without snow`() {
        fun chart(vararg snow: Double?, unit: TemperatureUnit = c) = content(
            week, unit = unit,
            weather = Weather(precipitation = Part.Ready(snow.mapIndexed { i, cm -> DailyPrecipitation(today.minusDays(i + 1L), 1.0, cm) })),
        ).section(SectionId.PRECIPITATION)!!.chart!!
        assertEquals(listOf("Precipitation, mm"), chart(0.04, null).plots.map { it.label })
        assertEquals(listOf("Precipitation, mm", "Snowfall, cm"), chart(0.1).plots.map { it.label })
        assertEquals(listOf("Precipitation, in", "Snowfall, in"), chart(5.0, unit = f).plots.map { it.label })
        assertEquals(listOf(5.0, 2.0), chart(0.1).let { listOf(it.top(), it.top(1)) })
        assertEquals(listOf(0.2, 2.0), chart(5.0, unit = f).let { listOf(it.top(), it.top(1)) })
    }

    @Test
    fun `axes cover their values in at most 6 steps`() {
        fun air(aqi: Double, uv: Double? = null, birch: Double? = null) =
            content(week, weather = Weather(air = Part.Ready(AirPeriod(listOf(AirReading(Slot.DAY, today, aqi, 1.0, uv, null, birch, null))))))
        fun aqiTop(aqi: Double) = air(aqi).section(SectionId.AIR)!!.chart!!.top()
        assertEquals(listOf(60.0, 80.0, 120.0, 160.0, 240.0, 300.0), listOf(12.0, 61.0, 120.0, 121.0, 240.0, 241.0).map(::aqiTop))
        fun uvTop(uv: Double) = air(1.0, uv).section(SectionId.UV_POLLEN)!!.chart!!.top()
        assertEquals(listOf(6.0, 12.0, 16.0), listOf(1.0, 11.0, 13.0).map(::uvTop))
        assertEquals(listOf("0", "500", "1,000", "1,500", "2,000", "2,500"), air(1.0, 1.0, 2100.0).section(SectionId.UV_POLLEN)!!.chart!!.plots[1].axis.map { it.text })
        listOf(0.3, 1.0, 7.0, 13.0, 99.0, 1234.0).forEach { max ->
            val ticks = ticksFromZero(max, roundSteps(0.05), text = ::plainNumber)
            assertTrue("$max: $ticks", ticks.size in 2..7 && ticks.first().value == 0.0 && ticks.last().value >= max)
        }
        assertEquals(listOf("0", "0.05", "0.1", "0.15", "0.2"), ticksFromZero(0.2, roundSteps(0.05), text = ::plainNumber).map { it.text })
    }

    @Test
    fun `a steady sea keeps an axis of at least 4 or 7 degrees`() {
        fun axis(unit: TemperatureUnit, vararg values: Double) = content(
            week, unit = unit, weather = Weather(sea = Part.Ready(values.mapIndexed { i, it -> SeaReading(Slot.DAY, today.minusDays(i.toLong()), it) })),
        ).section(SectionId.SEA)!!.chart!!.plots.single().axis.map { it.value }
        listOf(axis(c, 8.0), axis(c, 8.0, 8.2), axis(c, -1.8, 29.0)).forEach { assertTrue("$it", it.last() - it.first() >= 4) }
        axis(f, 8.0, 8.1).let { assertTrue("$it", it.last() - it.first() >= 7 && it.first() < 46.4 && it.last() > 46.6) }
        assertNull(content(week, weather = Weather(sea = Part.Ready(emptyList()))).section(SectionId.SEA))
    }

    @Test
    fun `few recorded days keep the whole period`() {
        fun chart(days: Int) = content(Period.MONTH.endingOn(today), weather = Weather(sunshine = Part.Ready((1..days).map { DailySunshine(today.minusDays(it.toLong()), 0.0) })))
            .section(SectionId.SUNSHINE)!!.chart!!
        assertEquals(listOf(true, true, true, false), (1..4).map { chart(it).isSparse })
        assertEquals(30, chart(1).dates.size)
        assertEquals(listOf("0.0 h", "Not recorded"), chart(1).series.single().texts.takeLast(2))
        assertEquals(listOf(today.minusDays(2), today.minusDays(1)), chart(2).recorded)
    }

    @Test
    fun `a day without a snowfall value has no snow line, as on the website`() {
        val days = listOf(DailyPrecipitation(today.minusDays(1), 1.0, null), DailyPrecipitation(today.minusDays(2), 2.0, 3.0))
        val chart = content(week, weather = Weather(precipitation = Part.Ready(days))).section(SectionId.PRECIPITATION)!!.chart!!
        assertEquals(
            listOf("Dec 27. Precipitation 2 mm. Snowfall 3 cm", "Dec 28. Precipitation 1 mm", "Dec 29. Precipitation Not recorded"),
            (4..6).map { readoutDescription(chart, it) },
        )
    }
}
