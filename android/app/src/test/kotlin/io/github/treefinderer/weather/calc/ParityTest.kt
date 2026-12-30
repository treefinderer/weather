package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.data.objects
import io.github.treefinderer.weather.data.parseJson
import io.github.treefinderer.weather.data.text
import io.github.treefinderer.weather.data.toAir
import io.github.treefinderer.weather.data.toCity
import io.github.treefinderer.weather.data.toPrecipitation
import io.github.treefinderer.weather.data.toReading
import io.github.treefinderer.weather.data.toReadings
import io.github.treefinderer.weather.data.toSea
import io.github.treefinderer.weather.data.toSunshine
import io.github.treefinderer.weather.model.AirPeriod
import io.github.treefinderer.weather.model.CardWeather
import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.HistoryRows
import io.github.treefinderer.weather.model.Latest
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.model.Weather
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate

/** The app must show what the website shows: both suites read tests/fixtures/android-parity.json (specs 0013 and 0029). */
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
        assertEquals("both units for every city", cities.size * 2, checked)
    }

    @Test
    fun histories() {
        var checked = 0
        cities.forEach { row ->
            val city = row.toCity()!!
            row.getValue("expected").jsonObject["history"].objects().forEach { expected ->
                val period = Period.entries.single { "${it.days}d" == expected.string("period") }
                val source = SourceChoice.entries.single { (it.provider?.key ?: "avg") == expected.string("source") }
                val where = "${city.name} $period $source ${expected.string("unit")}"
                val range = period.endingOn(todayIn(city.timezone, now))
                assertEquals(where, LocalDate.parse(expected.string("from")), range.from)
                assertEquals(where, LocalDate.parse(expected.string("to")), range.to)
                check(where, expected, historyContent(row.input(period, source, unitOf(expected))))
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
        val drawn = shown.chart(SectionId.TEMPERATURE)
        assertEquals("$where labels", chart.getValue("labels").jsonArray.map { it.jsonPrimitive.content }, drawn.dates.map(Format::day))
        assertEquals("$where lines", listOf(numbers(chart["day"]), numbers(chart["night"])), drawn.series.map { it.values })
        assertEquals("$where summary", chart.string("summary"), drawn.summary)
        // The readout says what the table says.
        assertEquals("$where texts", shown.table.reversed().map { it.day.temperature to it.night.temperature }, drawn.series[0].texts.zip(drawn.series[1].texts))

        check("$where wind", expected.getValue("wind").jsonObject, shown.section(SectionId.WIND))
        check("$where humidity", expected.getValue("humidity").jsonObject, shown.section(SectionId.HUMIDITY))
    }

    @Test
    fun `daylight, sunshine, air, UV and pollen, rain and snow, and sea`() {
        val names = mapOf(
            "daylight" to SectionId.DAYLIGHT, "sunshine" to SectionId.SUNSHINE, "air" to SectionId.AIR,
            "uv_pollen" to SectionId.UV_POLLEN, "precip" to SectionId.PRECIPITATION, "sea" to SectionId.SEA,
        )
        var checked = 0
        cities.forEach { row ->
            row.getValue("expected").jsonObject["weather"].objects().forEach { expected ->
                val period = Period.entries.single { "${it.days}d" == expected.string("period") }
                val shown = historyContent(row.input(period, SourceChoice.AVERAGE, unitOf(expected)))
                names.forEach { (name, id) ->
                    val where = "${row.text("name")} $period ${expected.string("unit")} $name"
                    val section = expected.getValue(name).jsonObject
                    // An inland city has no sea on either.
                    val offered = section["tiles"].orEmpty().isNotEmpty() || section.string("message").isNotEmpty()
                    if (offered) check(where, section, shown.section(id)) else assertEquals(where, null, shown.sections.find { it.id == id })
                    checked++
                }
            }
        }
        assertEquals("both units for every city, and a second period", (cities.size + 1) * 2 * names.size, checked)
    }

    /** The website's tiles, message, spoken sentence and lines, against the parts of a section that show the same. */
    private fun check(where: String, expected: JsonObject, shown: Section) {
        assertEquals("$where tiles", expected["tiles"].orEmpty().map { tile -> tile.jsonArray.map { it.jsonPrimitive.content } }, tiles(shown))
        assertEquals("$where message", expected.string("message"), if (shown.id == SectionId.DAYLIGHT) shown.notes.single() else shown.message.orEmpty())
        assertEquals("$where spoken", expected.string("spoken"), shown.chart?.summary.orEmpty())

        // The website leaves out a line without a value. The app does too for daily totals, and says a dash elsewhere (design brief 0029).
        val missing = if (shown.id == SectionId.SUNSHINE || shown.id == SectionId.PRECIPITATION) null else NONE
        val lines = expected["lines"].objects().map { line ->
            val texts = line.getValue("texts").jsonArray.map { if (it is JsonNull) missing else it.jsonPrimitive.content }
            Triple(line.string("label").removePrefix("Sea · "), numbers(line["values"]), texts)
        }
        val chart = shown.chart
        val series = chart?.series.orEmpty().map { Triple(it.name, it.values, it.texts) }
        val marks = chart?.marks.orEmpty().map { mark ->
            val at = chart!!.dates.indices.map { it == mark.index }
            Triple(mark.name, at.mapIndexed { i, on -> if (on) chart.series[0].values[i] else null }, at.map { if (it) mark.name else NONE })
        }
        // Browser and phone calculate daylight within a billionth of an hour of each other, not to the last digit.
        fun List<Triple<String, List<Double?>, List<String?>>>.close() =
            if (shown.id != SectionId.DAYLIGHT) this else map { line -> line.copy(second = line.second.map { it?.let { hours -> Math.round(hours * 1e9) / 1e9 } }) }
        assertEquals("$where lines", lines.close(), (series + marks).close())
    }

    /** The website's tiles, put together from a section's number, captions and facts. */
    private fun tiles(shown: Section): List<List<String>> {
        val at = shown.captions.first().substringAfter(" · ")
        val key = shown.key.orEmpty()
        val facts = shown.facts.map { listOf(it.label, it.value, it.note!!) }
        val short = shown.facts.map { listOf("${it.label} ${it.value}", it.note!!) }
        return when (shown.id) {
            SectionId.DAYLIGHT, SectionId.TEMPERATURE -> emptyList()
            SectionId.AIR -> listOf(listOf("Air quality peak", key, if (shown.message != null) "Not recorded yet" else at))
            SectionId.UV_POLLEN -> if (shown.message != null) listOf(listOf("UV and pollen peak", key, "Not recorded yet")) else {
                assertEquals("a line for each type", shown.facts.map { "${it.label} ${it.value}" }, shown.captions.drop(1))
                listOf(listOf(key, at)) + short
            }
            SectionId.SUNSHINE, SectionId.PRECIPITATION -> if (shown.message != null) emptyList() else {
                listOf(listOf(shown.captions.first().substringBefore(" · "), key, at) + shown.captions.drop(1)) + facts
            }
            SectionId.WIND, SectionId.HUMIDITY, SectionId.SEA -> if (shown.message != null) emptyList() else {
                listOf(listOf("${shown.captions.first().substringBefore(" · ")} $key", at)) + short
            }
        }
    }

    @Test
    fun cards() {
        var checked = 0
        cities.forEach { row ->
            val weather = CardWeather(
                Latest(row["latest_air"].row()?.toAir()), Latest(row["latest_sea"].row()?.toSea()), Latest(row["latest_sunshine"].row()?.toSunshine()),
            )
            val city = row.toCity()!!
            val card = CityWithLatest(city, row["latest"].toReadings(), weather)
            row.getValue("expected").jsonObject["card"].objects().forEach { expected ->
                val unit = unitOf(expected)
                val where = "${city.name} $unit card"
                val shown = cardExtras(card, headline(card.latest, unit), unit, todayIn(city.timezone, now))
                assertEquals(where, expected.string("air"), "Air quality: ${shown.air?.aqi ?: "not recorded yet"}")
                assertEquals(where, expected.string("air_caption"), shown.airWhen.orEmpty())
                assertEquals(where, expected.string("pm2_5"), shown.pm25?.let { "PM2.5 $it" }.orEmpty())
                assertEquals(where, expected.string("uv"), shown.uv.orEmpty())
                assertEquals(where, expected.string("pollen"), shown.pollen.orEmpty())
                assertEquals(where, expected.string("sunshine"), shown.sunshine.orEmpty())
                assertEquals(where, expected.string("sea"), shown.sea.orEmpty())
                assertEquals(where, expected.string("sea_caption"), shown.seaWhen.orEmpty())
                val readings = expected["readings"].orEmpty().map { cell -> cell.jsonArray.map { it.jsonPrimitive.content } }
                assertEquals(where, readings, shown.readings.flatMap { slot ->
                    slot.sources.map { listOf(slot.slot.label, it.provider.label, it.date ?: "No reading yet") + it.values.map { value -> value.second } }
                })
                checked++
            }
        }
        assertEquals("both units for every city", cities.size * 2, checked)
    }

    @Test
    fun `hours of daylight`() {
        val expected = fixture["daylight"].objects()
        assertTrue(expected.size >= 10)
        expected.forEach {
            assertEquals("$it", it.string("text"), Format.daylight(daylight(it.getValue("lat").jsonPrimitive.doubleOrNull, LocalDate.parse(it.string("date")))))
        }
    }

    private fun JsonElement?.row() = this as? JsonObject

    private fun JsonElement?.orEmpty(): JsonArray = this as? JsonArray ?: JsonArray(emptyList())

    /** A city's rows of a period, as the server would send them. */
    private fun JsonObject.input(period: Period, source: SourceChoice, unit: TemperatureUnit): HistoryInput {
        val city = toCity()!!
        val range = period.endingOn(todayIn(city.timezone, now))
        fun <T> rows(key: String, map: (JsonObject) -> T?) =
            this[key].objects().filter { LocalDate.parse(it.string("local_date")) in range.from..range.to }.mapNotNull(map)
        val weather = Weather(
            air = Part.Ready(AirPeriod(rows("air") { it.toAir() })),
            sea = Part.Ready(rows("sea") { it.toSea() }),
            precipitation = Part.Ready(rows("precip") { it.toPrecipitation() }),
            sunshine = Part.Ready(rows("sunshine") { it.toSunshine() }),
        )
        return HistoryInput(HistoryRows(rows("readings") { it.toReading() }, weather), source, unit, range, todayIn(city.timezone, now), city.lat)
    }

    private fun HistoryContent.section(id: SectionId) = sections.single { it.id == id }
    private fun HistoryContent.chart(id: SectionId) = section(id).chart!!

    private fun cells(expected: JsonElement?) = expected!!.jsonObject.let { slot ->
        listOf("temperature", "feels_like", "humidity", "wind", "precipitation", "conditions", "aqi", "pm2_5").map { slot.string(it) }
    }

    private fun cells(shown: Cells) =
        listOf(shown.temperature, shown.feelsLike, shown.humidity, shown.wind, shown.precipitation, shown.conditions) +
            listOf(shown.air!!.aqi, shown.air.pm25.removeSuffix(" µg/m³"))

    private fun numbers(line: JsonElement?) = (line as JsonArray).map { if (it is JsonNull) null else it.jsonPrimitive.double }
}
