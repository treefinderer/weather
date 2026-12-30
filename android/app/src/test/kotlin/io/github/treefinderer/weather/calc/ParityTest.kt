package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.data.objects
import io.github.treefinderer.weather.data.parseJson
import io.github.treefinderer.weather.data.text
import io.github.treefinderer.weather.data.toCity
import io.github.treefinderer.weather.data.toReadings
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate

/** The app must show what the website shows: both suites read tests/fixtures/android-parity.json (spec 0013). */
class ParityTest {
    private val fixture = parseJson(File(System.getProperty("parityFixture")!!).readText()).jsonObject
    private val now = Instant.parse(fixture.string("now"))
    private val cities = fixture["cities"].objects()

    /** Empty where the website shows nothing. */
    private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content

    private fun unitOf(expected: JsonObject) = TemperatureUnit.valueOf(expected.string("unit"))

    @Test
    fun headlines() {
        var checked = 0
        cities.forEach { row ->
            row.getValue("expected").jsonObject["headline"].objects().forEach { expected ->
                val shown = headline(row["latest"].toReadings(), unitOf(expected))
                val where = "${row.text("name")} ${expected.text("unit")}"
                assertEquals(where, expected.string("temperature"), shown?.temperature)
                assertEquals(where, expected.string("condition"), shown?.condition.orEmpty())
                assertEquals(where, expected.string("caption"), shown?.caption)
                checked++
            }
        }
        assertEquals("headlines in the fixture", 6, checked)
    }

    @Test
    fun histories() {
        var checked = 0
        cities.forEach { row ->
            val city = row.toCity()!!
            val all = row["readings"].toReadings()
            row.getValue("expected").jsonObject["history"].objects().forEach { expected ->
                val period = Period.entries.single { "${it.days}d" == expected.string("period") }
                val source = SourceChoice.entries.single { (it.provider?.key ?: "avg") == expected.string("source") }
                val where = "${city.name} $period $source ${expected.string("unit")}"
                val range = period.endingOn(todayIn(city.timezone, now))
                assertEquals(where, LocalDate.parse(expected.string("from")), range.from)
                assertEquals(where, LocalDate.parse(expected.string("to")), range.to)
                val rows = all.filter { it.date in range.from..range.to }
                check(where, expected, historyContent(rows, source, unitOf(expected), range))
                checked++
            }
        }
        val inFixture = cities.sumOf { it.getValue("expected").jsonObject["history"].objects().size }
        assertEquals("histories in the fixture", inFixture, checked)
        assertEquals("all three sources in both units for every city", true, checked >= cities.size * 6)
    }

    private fun check(where: String, expected: JsonObject, shown: HistoryContent) {
        val tiles = expected["tiles"].objects().map { listOf(it.string("label"), it.string("value"), it.string("caption")) }
        assertEquals("$where tiles", tiles, shown.tiles.map { listOf(it.label, it.value, it.caption.orEmpty()) })

        val table = expected["table"].objects().map { listOf(it.string("date"), it.string("label")) + cells(it["day"]) + cells(it["night"]) }
        assertEquals("$where table", table, shown.table.map { listOf(it.date.toString(), it.label) + cells(it.day) + cells(it.night) })

        val chart = expected.getValue("chart").jsonObject
        assertEquals("$where labels", chart.getValue("labels").jsonArray.map { it.jsonPrimitive.content }, shown.chart.dates.map(Format::day))
        assertEquals("$where day line", numbers(chart["day"]), shown.chart.day)
        assertEquals("$where night line", numbers(chart["night"]), shown.chart.night)
        assertEquals("$where summary", chart.string("summary"), shown.chart.summary)
    }

    private fun cells(expected: JsonElement?) = expected!!.jsonObject.let { slot ->
        listOf("temperature", "feels_like", "humidity", "wind", "precipitation", "conditions").map { slot.string(it) }
    }

    private fun cells(shown: Cells) =
        listOf(shown.temperature, shown.feelsLike, shown.humidity, shown.wind, shown.precipitation, shown.conditions)

    private fun numbers(line: JsonElement?) = (line as JsonArray).map { if (it is JsonNull) null else it.jsonPrimitive.double }
}
