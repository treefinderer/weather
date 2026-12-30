package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.Samples
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import org.junit.Assert.assertEquals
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

    private fun content(range: DateRange, readings: List<Reading> = Samples.readings(range.from, range.to)) =
        historyContent(readings, SourceChoice.AVERAGE, c, range)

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
        assertEquals("Day and night temperature, Nov 30 to Dec 29, Average. Day no readings, night no readings.", shown.chart.summary)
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
        assertEquals(36, shown.chart.day.count { it == null })
    }

    @Test
    fun `the table lists dates only the other source has`() {
        val rows = listOf(
            Reading(Provider.OPEN_METEO, Slot.DAY, today, temperatureC = 1.0),
            Reading(Provider.MET_NORWAY, Slot.DAY, today.minusDays(2), temperatureC = 2.0),
        )
        val shown = historyContent(rows, SourceChoice.OPEN_METEO, c, Period.WEEK.endingOn(today))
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
    }
}
