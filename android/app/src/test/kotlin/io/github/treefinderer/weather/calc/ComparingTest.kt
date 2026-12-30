package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.Samples
import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.DailyPrecipitation
import io.github.treefinderer.weather.model.HistoryRows
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.model.Weather
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** What the shared fixture doesn't cover of comparing, averages and source agreement: states, plots, axes and labels. */
class ComparingTest {
    private val today = LocalDate.of(2026, 12, 29)
    private val now = Instant.parse("2026-12-29T10:30:00Z")
    private val c = TemperatureUnit.C
    private val f = TemperatureUnit.F
    private val week = Period.WEEK.endingOn(today)
    private val oslo = Samples.oslo
    private val lisbon = Samples.lisbon

    private fun rows(range: DateRange = week, weather: Weather = Samples.weather(range.from, range.to), change: (Reading) -> Reading = { it }) =
        HistoryRows(Samples.readings(range.from, range.to).map(change), weather)

    private fun content(
        other: Part<HistoryRows>? = null,
        range: DateRange = week,
        main: HistoryRows = rows(range),
        second: City = oslo,
        unit: TemperatureUnit = c,
    ): HistoryContent {
        val comparison = other?.let { comparison(lisbon, second, listOf(lisbon, second), now, it) }
        return historyContent(HistoryInput(main, SourceChoice.AVERAGE, unit, range, today, lisbon.lat, comparison))
    }

    private fun HistoryContent.section(id: SectionId) = sections.single { it.id == id }
    private fun HistoryContent.chart(id: SectionId) = section(id).chart!!
    private fun Chart.outline() = plots.map { plot -> plot.label to plot.series.map { it.name to it.compared } }

    private fun warmer(by: Double): Part<HistoryRows> = Part.Ready(rows { it.copy(temperatureC = it.temperatureC!! + by) })

    @Test
    fun `day and night get a plot each with the same axis while comparing`() {
        val shown = content(warmer(30.0))
        fun plots(suffix: String) = listOf("Day (12pm)", "Night (12am)").map { slot ->
            slot + suffix to listOf("Lisbon · $slot" to false, "Oslo · $slot" to true)
        }
        assertEquals(plots(""), shown.chart(SectionId.TEMPERATURE).outline())
        assertEquals(plots(""), shown.chart(SectionId.HUMIDITY).outline())
        assertEquals(plots(", km/h"), shown.chart(SectionId.WIND).outline())
        assertEquals(plots(", European AQI"), shown.chart(SectionId.AIR).outline())
        listOf(SectionId.TEMPERATURE, SectionId.WIND, SectionId.HUMIDITY, SectionId.AIR).forEach { id ->
            val (day, night) = shown.chart(id).plots
            assertEquals("$id", day.axis, night.axis)
        }
        val temperature = shown.chart(SectionId.TEMPERATURE)
        val values = temperature.series.flatMap { it.values }.filterNotNull()
        assertTrue(temperature.plots[0].axis.let { it.first().value <= values.min() && it.last().value >= values.max() })
        assertEquals(listOf(SeriesStyle.DAY, SeriesStyle.DAY, SeriesStyle.NIGHT, SeriesStyle.NIGHT), temperature.series.map { it.style })
        assertTrue("each AQI has its swatch", shown.chart(SectionId.AIR).series.all { line -> line.bands!!.map { it == null } == line.values.map { it == null } })
        assertEquals("the closed row stays the main city's", content().section(SectionId.TEMPERATURE).captions, shown.section(SectionId.TEMPERATURE).captions)
    }

    @Test
    fun `daylight, sunshine and UV share a plot, and the sea isn't compared`() {
        val shown = content(warmer(1.0))
        assertEquals(listOf(null to listOf("Lisbon · Daylight" to false, "Oslo · Daylight" to true)), shown.chart(SectionId.DAYLIGHT).outline())
        assertEquals(listOf(null to listOf("Lisbon · Sunshine" to false, "Oslo · Sunshine" to true)), shown.chart(SectionId.SUNSHINE).outline())
        assertEquals("UV" to listOf("Lisbon · UV (12pm)" to false, "Oslo · UV (12pm)" to true), shown.chart(SectionId.UV_POLLEN).outline().first())
        assertTrue(shown.chart(SectionId.UV_POLLEN).plots.drop(1).flatMap { it.series }.none { it.compared })
        assertEquals(content().section(SectionId.SEA), shown.section(SectionId.SEA))
    }

    @Test
    fun `each city has its own rain and snow plots, with one axis for rain and one for snow`() {
        fun part(mm: Double, cm: Double) = Weather(precipitation = Part.Ready(listOf(DailyPrecipitation(today.minusDays(1), mm, cm))))
        val both = content(Part.Ready(rows(weather = part(40.0, 12.0))), main = rows(weather = part(1.0, 0.2))).chart(SectionId.PRECIPITATION)
        assertEquals(
            listOf("Lisbon · Precipitation, mm", "Oslo · Precipitation, mm", "Lisbon · Snowfall, cm", "Oslo · Snowfall, cm"),
            both.plots.map { it.label },
        )
        assertEquals(listOf(false, true, false, true), both.series.map { it.compared })
        assertEquals(both.plots[0].axis, both.plots[1].axis)
        assertEquals(both.plots[2].axis, both.plots[3].axis)
        assertTrue(both.plots[0].axis.last().value >= 40)
        val inches = content(Part.Ready(rows(weather = part(40.0, 12.0))), main = rows(weather = part(1.0, 0.0)), unit = f).chart(SectionId.PRECIPITATION)
        assertEquals(listOf("Lisbon · Precipitation, in", "Oslo · Precipitation, in", "Oslo · Snowfall, in"), inches.plots.map { it.label })
        val alone = content(main = rows(weather = part(1.0, 0.2))).chart(SectionId.PRECIPITATION)
        assertEquals(listOf("Precipitation, mm", "Snowfall, cm"), alone.plots.map { it.label })
    }

    @Test
    fun `before the second city's rows arrive, and when they fail, only daylight is compared`() {
        val alone = content()
        listOf(Part.Loading to "Loading Oslo…", Part.Failed to "Couldn't load Oslo's readings.").forEach { (rows, message) ->
            val comparison = comparison(lisbon, oslo, listOf(lisbon, oslo), now, rows)
            assertEquals(message, comparison.message)
            assertEquals(rows is Part.Failed, comparison.failed)
            val shown = content(rows)
            assertEquals(Difference(NONE, "No shared readings in this period"), shown.difference)
            assertEquals(alone.sections.drop(1), shown.sections.drop(1))
            assertEquals(2, shown.chart(SectionId.DAYLIGHT).series.size)
        }
        assertNull(alone.difference)
    }

    @Test
    fun `a missing part of the second city leaves its other lines`() {
        val shown = content(Part.Ready(rows(weather = Weather(Part.Failed, Part.Failed, Part.Loading, Part.NotOffered))))
        assertEquals(2, shown.chart(SectionId.TEMPERATURE).plots.size)
        listOf(SectionId.AIR, SectionId.UV_POLLEN, SectionId.PRECIPITATION, SectionId.SUNSHINE).forEach { id ->
            assertEquals(content().section(id), shown.section(id))
        }
        assertNull("no latitude, no daylight", content(warmer(1.0), second = oslo.copy(lat = null)).chart(SectionId.DAYLIGHT).series.find { it.compared })
    }

    @Test
    fun `the difference rounds halves up and has no minus sign`() {
        fun value(by: Double, unit: TemperatureUnit = c) = content(
            Part.Ready(HistoryRows(listOf(Reading(Provider.OPEN_METEO, Slot.DAY, today, by)))),
            main = HistoryRows(listOf(Reading(Provider.OPEN_METEO, Slot.DAY, today, 0.0))), unit = unit,
        ).difference!!.value
        assertEquals("Oslo about the same", value(0.0))
        assertEquals("Oslo about the same", value(-0.05))
        assertEquals("Oslo 0.1°C warmer", value(0.05))
        assertEquals("Oslo 0.2°C colder", value(-0.25))
        assertEquals("Oslo 0.1°F warmer", value(0.05, f))
        assertEquals("Oslo 12.0°C colder", value(-12.0))
    }

    @Test
    fun `cities to compare with`() {
        assertEquals(listOf(oslo), comparableCities(lisbon.id, listOf(lisbon, oslo)))
        assertEquals(emptyList<City>(), comparableCities(lisbon.id, listOf(lisbon)))
    }

    @Test
    fun `averages name weeks and months, keep every marker, and never compare`() {
        val range = Period.QUARTER.endingOn(today)
        val shown = content(Part.Ready(rows(range)), range)
        val chart = shown.averages!!.chart!!
        assertEquals("Weekly averages", shown.averages.title)
        assertEquals("Week of Sep 28", chart.label(0))
        assertEquals("a Monday before the period", LocalDate.of(2026, 9, 28), chart.dates.first())
        assertTrue(chart.alwaysMarkers)
        assertEquals(listOf("Day (12pm)", "Night (12am)"), chart.series.map { it.name })
        val first = chart.series[0]
        assertEquals("${plainNumber(first.values[0]!!.toBigDecimal())}°C", first.texts[0])
        assertEquals("Dec 29", shown.chart(SectionId.WIND).let { it.label(it.dates.lastIndex) })
        assertNull(content().averages)
    }

    private fun gaps(vararg gaps: Pair<Double, Double>, unit: TemperatureUnit = c) = content(
        main = HistoryRows(
            gaps.flatMapIndexed { i, (day, night) ->
                listOf(Slot.DAY to day, Slot.NIGHT to night).flatMap { (slot, gap) ->
                    listOf(Reading(Provider.OPEN_METEO, slot, today.minusDays(i.toLong()), gap), Reading(Provider.MET_NORWAY, slot, today.minusDays(i.toLong()), 0.0))
                }
            },
        ),
        unit = unit,
    )

    @Test
    fun `a gap is large over 3 degrees, to 2 decimals`() {
        fun large(gap: Double) = SourceGap(today, Slot.DAY, gap).isLarge
        assertEquals(listOf(false, false, false, true, true), listOf(3.0, -3.0, 3.0000000000000009, 3.005, -3.01).map(::large))
        val shown = gaps(3.0 to -3.0, -3.01 to 1.0, unit = f).agreement!!
        assertEquals("Days over 5.4°F", shown.heading)
        assertEquals(listOf(LargeGapDay(today.minusDays(1), "Dec 28 · 5.4°F")), shown.days)
    }

    @Test
    fun `the agreement axis has a sign on both sides of 0`() {
        val axis = gaps(1.0 to -0.5).agreement!!.section.chart!!.plots.single().axis
        assertEquals(listOf("−2°", "−1°", "0°", "+1°", "+2°"), axis.map { it.text })
        val wide = gaps(6.5 to 0.0, unit = f).agreement!!.section.chart!!.plots.single().axis.map { it.value }
        assertTrue("$wide", 0.0 in wide && wide.first() <= -4 && wide.last() >= 11.7)
    }

    @Test
    fun `ten days show at first, and each is found in the table`() {
        val ten = gaps(*Array(10) { 4.0 to 0.0 }).agreement!!
        assertNull(ten.showAll)
        assertEquals(10, ten.newest.size)
        val range = Period.QUARTER.endingOn(today)
        val shown = content(range = range)
        assertEquals(listOf(0, 0, 1, 2), listOf(0L, 30L, 31L, 89L).map { shown.pageOf(today.minusDays(it)) })
        assertNull(shown.pageOf(today.plusDays(1)))
    }

    @Test
    fun `nothing recorded shows none of it`() {
        val shown = content(warmer(1.0), main = HistoryRows(emptyList()), range = Period.QUARTER.endingOn(today))
        assertEquals(listOf(null, null, null), listOf(shown.difference, shown.averages, shown.agreement))
        assertNotNull(content().agreement)
    }
}
