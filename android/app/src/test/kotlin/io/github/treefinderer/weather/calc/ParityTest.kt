package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.FakeMemory
import io.github.treefinderer.weather.data.objects
import io.github.treefinderer.weather.data.parseJson
import io.github.treefinderer.weather.data.text
import io.github.treefinderer.weather.data.toAir
import io.github.treefinderer.weather.data.toAlert
import io.github.treefinderer.weather.data.toCity
import io.github.treefinderer.weather.data.toEmailSettings
import io.github.treefinderer.weather.data.toPicture
import io.github.treefinderer.weather.data.toPlaces
import io.github.treefinderer.weather.data.toPrecipitation
import io.github.treefinderer.weather.data.toReading
import io.github.treefinderer.weather.data.toReadings
import io.github.treefinderer.weather.data.toSea
import io.github.treefinderer.weather.data.toSunshine
import io.github.treefinderer.weather.model.AirPeriod
import io.github.treefinderer.weather.model.CardWeather
import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.FollowedCity
import io.github.treefinderer.weather.model.HistoryRows
import io.github.treefinderer.weather.model.Latest
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.Picture
import io.github.treefinderer.weather.model.Pictures
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.model.Weather
import io.github.treefinderer.weather.model.Webcam
import java.io.File
import java.time.Instant
import java.time.LocalDate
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
                check(where, expected, historyContent(row.input(range, source, unitOf(expected))))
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
                val shown = historyContent(row.input(period.endingOn(todayIn(row.toCity()!!.timezone, now)), SourceChoice.AVERAGE, unitOf(expected)))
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
        checkChart(where, expected, shown)
    }

    /** The spoken sentence and the lines. Comparing, the app has other plots than the website, so only then in any order. */
    private fun checkChart(where: String, expected: JsonObject, shown: Section) {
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
            Triple(mark.name, at.mapIndexed { i, on -> if (on) mark.value ?: chart.series[0].values[i] else null }, at.map { if (it) mark.name else NONE })
        }
        // Browser and phone calculate daylight within a billionth of an hour of each other, not to the last digit.
        fun List<Triple<String, List<Double?>, List<String?>>>.close() =
            if (shown.id != SectionId.DAYLIGHT) this else map { line -> line.copy(second = line.second.map { it?.let { hours -> Math.round(hours * 1e9) / 1e9 } }) }
        val comparing = chart?.series.orEmpty().any { it.compared }
        fun List<Triple<String, List<Double?>, List<String?>>>.ordered() = if (comparing) sortedBy { it.first } else this
        assertEquals("$where lines", lines.close().ordered(), (series + marks).close().ordered())
    }

    /** The website's tiles, put together from a section's number, captions and facts. */
    private fun tiles(shown: Section): List<List<String>> {
        val at = shown.captions.first().substringAfter(" · ")
        val key = shown.key.orEmpty()
        val facts = shown.facts.map { listOf(it.label, it.value, it.note!!) }
        val short = shown.facts.map { listOf("${it.label} ${it.value}", it.note!!) }
        return when (shown.id) {
            SectionId.DAYLIGHT, SectionId.TEMPERATURE, SectionId.PICTURES, SectionId.AVERAGES, SectionId.AGREEMENT, SectionId.STORY, SectionId.GOOD_DAYS, SectionId.GAME -> emptyList()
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

    // --- Phase 2 ---

    private val phase2 = fixture.getValue("phase2").jsonObject
    private val phase3 = fixture.getValue("phase3").jsonObject
    private val everyCity = (cities + phase2["cities"].objects() + phase3["cities"].objects()).associateBy { it.toCity()!!.id }
    private val cityList = (cities + phase2["cities"].objects()).map { it.toCity()!! }

    private fun JsonObject.city(key: String = "city") = everyCity.getValue(getValue(key).jsonPrimitive.content.toLong())
    private fun JsonObject.texts(key: String) = getValue(key).jsonArray.map { it.jsonPrimitive.content }
    private fun JsonObject.source() = SourceChoice.entries.single { (it.provider?.key ?: "avg") == string("source") }

    /** "7d", "12m" or "2026-09-01..2026-12-29", for a city. */
    private fun JsonObject.range(city: JsonObject): DateRange {
        val text = string("period")
        if (".." in text) return text.split("..").let { (from, to) -> DateRange(LocalDate.parse(from), LocalDate.parse(to)) }
        return Period.entries.single { "${it.days}d" == text || it == Period.YEAR && text == "12m" }.endingOn(todayIn(city.toCity()!!.timezone, now))
    }

    @Test
    fun `names of cities, some with twins`() {
        assertEquals(phase2.texts("labels"), cityList.map { shortName(it, cityList) })
    }

    @Test
    fun `custom ranges`() {
        val ranges = phase2["ranges"].objects()
        ranges.forEach { expected ->
            fun date(key: String) = expected.string(key).ifEmpty { null }?.let(LocalDate::parse)
            val shown = when (val check = checkRange(date("from"), date("to"), todayIn(expected.city().toCity()!!.timezone, now))) {
                is RangeCheck.Problem -> check.message to "7d"
                is RangeCheck.Valid -> "" to "${check.range.from}..${check.range.to}"
            }
            assertEquals("$expected", expected.string("message") to expected.string("period"), shown)
        }
        assertEquals("accepted, and each of the four messages", 5, ranges.map { it.string("message").substringBefore("(") }.distinct().size)
    }

    @Test
    fun averages() {
        val averages = phase2["averages"].objects()
        averages.forEach { expected ->
            val where = "${expected.string("period")} ${expected.string("source")} ${expected.string("unit")} averages"
            val city = expected.city()
            val shown = historyContent(city.input(expected.range(city), expected.source(), unitOf(expected))).averages
            assertEquals(where, expected.string("title"), shown?.title.orEmpty())
            val chart = shown?.chart
            assertEquals("$where labels", expected.texts("labels"), chart?.dates.orEmpty().indices.map { chart!!.label(it) })
            assertEquals("$where spoken", expected.string("spoken"), chart?.summary.orEmpty())
            assertEquals("$where lines", expected["lines"].objects().map { it.string("label") to numbers(it["values"]) }, chart?.series.orEmpty().map { it.name to it.values })
        }
        assertEquals("three sources in both units, for none, weeks and months", 30, averages.size)
    }

    @Test
    fun `a second city`() {
        var checked = 0
        phase2["compare"].objects().forEach { pair ->
            val main = pair.city()
            val other = pair.city("other")
            val range = pair.range(main)
            fun shown(source: SourceChoice, unit: TemperatureUnit): Pair<Comparison, HistoryContent> {
                val comparison = comparison(main.toCity()!!, other.toCity()!!, cityList, now, Part.Ready(other.input(range, source, unit).rows))
                return comparison to historyContent(main.input(range, source, unit).copy(comparison = comparison))
            }
            pair["by_source"].objects().forEach { expected ->
                val where = "${main.text("name")} with ${other.text("name")} ${expected.string("source")} ${expected.string("unit")}"
                val (comparison, content) = shown(expected.source(), unitOf(expected))
                assertEquals("$where message", expected.string("message"), comparison.message.orEmpty())
                assertEquals("$where difference", expected.texts("difference"), content.difference!!.let { listOf(it.value, it.caption) })
                val temperature = expected.getValue("temperature").jsonObject
                val chart = content.chart(SectionId.TEMPERATURE)
                assertEquals("$where spoken", temperature.string("spoken"), chart.summary)
                assertEquals("$where lines", temperature["lines"].objects().associate { it.string("label") to numbers(it["values"]) }, chart.series.associate { it.name to it.values })
                checkChart("$where wind", expected.getValue("wind").jsonObject, content.section(SectionId.WIND))
                checkChart("$where humidity", expected.getValue("humidity").jsonObject, content.section(SectionId.HUMIDITY))
                checked++
            }
            pair["by_unit"].objects().forEach { expected ->
                SourceChoice.entries.forEach { source ->
                    val where = "${main.text("name")} with ${other.text("name")} $source ${expected.string("unit")}"
                    val content = shown(source, unitOf(expected)).second
                    mapOf(
                        "daylight" to SectionId.DAYLIGHT, "sunshine" to SectionId.SUNSHINE, "air" to SectionId.AIR,
                        "uv_pollen" to SectionId.UV_POLLEN, "precip" to SectionId.PRECIPITATION,
                    ).forEach { (name, id) ->
                        val part = expected.getValue(name).jsonObject
                        val section = content.section(id)
                        checkChart("$where $name", part, section)
                        part.text("message")?.let { assertEquals("$where $name text", it, section.notes.single()) }
                        if ("compare" in part) assertEquals("$where $name total", part.string("compare"), section.compared.orEmpty())
                    }
                    checked++
                }
            }
        }
        assertEquals("eight pairs, three sources and both units", 8 * 12, checked)
    }

    @Test
    fun `source agreement`() {
        val agreements = phase2["agreement"].objects()
        agreements.forEach { expected ->
            val city = expected.city()
            val where = "${city.text("name")} ${expected.string("period")} ${expected.string("unit")} agreement"
            SourceChoice.entries.forEach { source ->
                val content = historyContent(city.input(expected.range(city), source, unitOf(expected)))
                val shown = content.agreement!!
                val section = shown.section
                val tiles = if (section.message != null) emptyList() else {
                    listOf(listOf("Average gap", section.key!!, shown.paired!!)) + section.facts.map { listOf(it.label, it.value, it.note!!) }
                }
                assertEquals("$where tiles", expected["tiles"].orEmpty().map { tile -> tile.jsonArray.map { it.jsonPrimitive.content } }, tiles)
                assertEquals("$where message", expected.string("message"), section.message ?: shown.noDays.orEmpty())
                assertEquals("$where heading", expected.string("heading"), shown.heading.orEmpty())
                assertEquals("$where first days", expected.string("first").toInt(), shown.newest.size)
                assertEquals("$where show all", expected.string("more"), shown.showAll.orEmpty())
                val days = expected["days"].orEmpty().map { day -> day.jsonArray.map { it.jsonPrimitive.content } }
                assertEquals("$where days", days, shown.days.map { day ->
                    val page = content.pageOf(day.date)!!
                    listOf("${day.date}", day.text, content.pageLabel(page), "${content.page(page).single { it.date == day.date }.date}")
                })
                assertEquals("$where spoken", expected.string("spoken"), section.chart?.summary.orEmpty())
                // The website's third line is the marks.
                val lines = expected["lines"].objects()
                assertEquals("$where lines", lines.take(2).map { line ->
                    Triple(line.string("label"), numbers(line["values"]), line.getValue("texts").jsonArray.map { if (it is JsonNull) NONE else it.jsonPrimitive.content })
                }, section.chart?.series.orEmpty().map { Triple(it.name, it.values, it.texts) })
                val marks = lines.drop(2).flatMap { line -> numbers(line["values"]).mapIndexedNotNull { i, v -> v?.let { Triple(line.string("label"), i, it) } } }
                assertEquals("$where marks", marks, section.chart?.marks.orEmpty().map { Triple(it.name, it.index, it.value) })
            }
        }
        assertEquals("both units for nine periods", 18, agreements.size)
    }

    // --- Phase 3 ---

    private val phase3Cities = phase3["cities"].objects().map { it.toCity()!! }

    private fun JsonObject.strings(key: String) = this[key].orEmpty().map { item -> item.jsonArray.map { it.jsonPrimitive.content } }

    @Test
    fun `weeks in a story`() {
        val stories = phase3["stories"].objects()
        var weeks = 0
        stories.forEach { expected ->
            val city = expected.city()
            val input = city.input(expected.range(city), expected.source(), unitOf(expected))
            val name = shortName(city.toCity()!!, phase3Cities)
            val where = "$name ${expected.string("period")} ${expected.string("source")} ${expected.string("unit")}"
            val shown = generateSequence(storyWeek(input, name, 0)) { if (it.hasPrevious) storyWeek(input, name, it.week + 1) else null }.toList()
            val wanted = expected["weeks"].objects()
            assertEquals("$where weeks", wanted.map { it.string("dates") }, shown.map { it.dates })
            wanted.zip(shown).forEach { (want, week) ->
                assertEquals(where, want.string("text"), week.story.text)
                assertEquals("$where ${week.dates}", want.string("previous") to want.string("next"), "${week.hasPrevious}" to "${week.hasNext}")
                assertEquals("$where ${week.dates}", want.string("hint"), week.hint.orEmpty())
                assertEquals("$where ${week.dates}", want.strings("facts"), week.story.facts.map { listOf(it.text, "${it.date}", it.kind!!.name.lowercase()) })
                weeks++
            }
            // Too far back stays on the oldest week.
            assertEquals(where, shown.lastOrNull(), storyWeek(input, name, 999))
        }
        assertEquals("seven periods, three sources and both units, and a year", 7 * 6 + 1, stories.size)
        assertTrue("$weeks weeks", weeks > 200)
    }

    @Test
    fun `good days`() {
        var checked = 0
        phase3["good_days"].objects().forEach { expected ->
            val city = expected.city()
            val main = city.toCity()!!
            val range = expected.range(city)
            val other = if (expected["other"] is JsonNull) null else expected.city("other")
            val input = city.input(range, expected.source(), TemperatureUnit.C).copy(
                comparison = other?.let { comparison(main, it.toCity()!!, phase3Cities, now, Part.Ready(it.input(range, expected.source(), TemperatureUnit.C).rows)) },
            )
            Activity.entries.forEach { activity ->
                val want = expected.getValue("activities").jsonObject.getValue(activity.key).jsonObject
                val shown = goodDays(input, shortName(main, phase3Cities), activity)
                val where = "${main.name} with ${other?.text("name")} ${expected.string("source")} $activity"
                assertEquals(where, want.string("sentence"), shown.sentence.orEmpty())
                assertEquals(where, want.string("message"), shown.message.orEmpty())
                val strip = if (shown.message != null) "" else shown.days.joinToString("") {
                    when (it.mark) { GoodDay.GOOD -> "G"; GoodDay.NOT_GOOD -> "B"; GoodDay.NO_READING -> "N" }
                }
                assertEquals(where, want.string("strip"), strip)
                assertEquals(where, want.texts("ends"), if (shown.message != null) emptyList<String>() else listOf(shown.firstLabel, shown.lastLabel))
                assertEquals(where, want.texts("names"), shown.good.map { shown.pick(it.date)!!.name })
                checked++
            }
        }
        assertEquals("six cases, three sources and four activities", 6 * 12, checked)
    }

    @Test
    fun `how good days are counted`() {
        TemperatureUnit.entries.forEach { unit ->
            assertEquals(phase3.getValue("rules").jsonObject.texts(unit.name), goodDayRules(unit).map { "${it.name}: ${it.text}" })
        }
    }

    @Test
    fun `games dealt from fixed random numbers`() {
        val games = phase3["games"].objects()
        games.forEachIndexed { index, expected ->
            val stored = expected["stored"] as? JsonObject
            // The website reads a stored score that can't be right as none.
            val memory = FakeMemory(score = stored?.let { GameScore(it.string("streak").toInt(), it.string("best").toInt()) }?.takeIf { it.streak >= 0 })
            val numbers = expected.getValue("random").jsonArray.map { it.jsonPrimitive.double }
            var used = 0
            val game = CityGame(memory) { numbers[used++] }
            val city = expected.city()
            val range = expected.range(city)
            val followed = expected.texts("followed").map { everyCity.getValue(it.toLong()) }
            val list = followed.map { it.toCity()!! }
            var view = GameView(city.toCity()!!.id, range, expected.source(), list.map { GameCity(it.id, shortName(it, list)) })
            game.show(view)

            val shown = mutableListOf(game.state.texts(view, unitOf(expected)) to used)
            expected.getValue("steps").jsonArray.map { it.jsonPrimitive.content }.forEach { step ->
                when (step) {
                    "play" -> game.play()!!.let { request ->
                        game.loaded(request, request.cityIds.associateWith { id ->
                            if ("$id" in expected.texts("failing")) Part.Failed else Part.Ready(everyCity.getValue(id).input(range, view.source, TemperatureUnit.C).rows.readings)
                        })
                    }
                    "next" -> game.next()
                    else -> if (step.toIntOrNull() != null) game.answer(game.state.players[step.toInt()].id) else {
                        view = view.copy(source = SourceChoice.entries.single { (it.provider?.key ?: "avg") == step })
                        game.show(view)
                    }
                }
                shown += game.state.texts(view, unitOf(expected)) to used
            }
            val cards = expected["cards"].objects()
            assertEquals("game ${index + 1}", cards.size, shown.size)
            cards.zip(shown).forEachIndexed { i, (want, have) ->
                val (texts, count) = have
                val where = "game ${index + 1} card $i"
                assertEquals(where, listOf("intro", "problem", "time", "result", "next", "score", "left", "play").map { want.text(it) }, listOf(
                    texts.intro, texts.problem, texts.reading?.time, texts.result, texts.next, texts.score, texts.leftOut,
                    if (!texts.showPlay) null else if (texts.playEnabled) "on" else "off",
                ))
                assertEquals(where, want.strings("values"), texts.reading?.values.orEmpty().map { it.toList() })
                assertEquals(where, want.strings("answers"), texts.answers.map { listOf("${it.city.id}", it.city.name, it.mark.note.orEmpty()) })
                assertEquals(where, want["link"].orEmpty().map { it.jsonPrimitive.content }, texts.link?.let { listOf(it.text, "${it.cityId}", "${it.date}") }.orEmpty())
                assertEquals("$where random numbers", want.string("used").toInt(), count)
            }
            val saved = expected["saved"] as? JsonObject
            // Without an answer, the website's browser still has what it had.
            if (saved != null) assertEquals("game ${index + 1}", GameScore(saved.string("streak").toInt(), saved.string("best").toInt()), memory.score)
            else assertEquals(null, memory.score)
        }
        assertEquals(8, games.size)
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

    /** Phase 4. What the writes send and say is in AccountWritesTest, from the same rows. */
    @Test
    fun `city search suggestions`() {
        val phase = fixture.getValue("phase4").jsonObject
        val followed = phase["followed"].objects().map { it.text("id")!!.toLong() }.toSet()
        fun rows(expected: JsonElement?) = expected!!.jsonArray.map { row -> row.jsonArray.map { it.jsonPrimitive.content } }
        fun rows(shown: List<Suggestion>) = shown.map { listOf(it.place.name, it.place.region, it.status.label, it.spoken, it.canAdd.toString()) }
        val searches = phase["searches"].objects()
        searches.forEach { search ->
            val places = (search["reply"] as? JsonObject)?.toPlaces().orEmpty()
            assertEquals(search.string("text"), rows(search["places"]), rows(suggestions(places, followed, null)))
        }
        val places = (searches[0]["reply"] as JsonObject).toPlaces()
        val ten = (searches[3]["reply"] as JsonObject).toPlaces().map { it.id }.toSet()
        val full = phase.getValue("full").jsonObject
        assertEquals(rows(full["places"]), rows(suggestions(places, ten, null)))
        assertEquals(full.string("count"), CityText.count(ten.size))
        assertEquals(full.string("message"), CityText.LIMIT)
        assertEquals("2 of 10 cities", phase.getValue("counts").jsonArray[0].jsonPrimitive.content)

        // While one is being added no other can be, and nothing can before the list has loaded.
        val adding = suggestions(places, followed, places[1].id)
        assertEquals(listOf("", "Adding…", "", "", "Added"), adding.map { it.status.label })
        assertEquals("Paris, Texas, United States, adding", adding[1].spoken)
        assertTrue(adding.none { it.canAdd } && suggestions(places, null, null).none { it.canAdd })
    }

    @Test
    fun `new passwords`() {
        val rows = fixture.getValue("phase4").jsonObject["passwords"].objects()
        rows.forEach { assertEquals("$it", it.string("message"), passwordProblem(it.string("password"), it.string("confirm"))) }
        assertTrue(rows.size >= 7)
        assertEquals(null, passwordProblem("Abcdefghi1", "Abcdefghi1"))
    }

    // --- Phase 5 ---

    private val phase5 = fixture.getValue("phase5").jsonObject
    private val picturedCities = phase5["cities"].objects()
    private val brokenFiles = picturedCities.flatMap { it.texts("broken") }

    /** A city's pictures as the app has them when the [server] does this. */
    private fun JsonObject.pictures(server: String): Part<Pictures> {
        if (server == "no list") return Part.Failed
        val gone = texts("unsigned")
        val rows = this["pictures"].objects().map { it.toPicture()!! }
        return Part.Ready(Pictures(rows.map { it.copy(address = if (server == "no urls" || it.path in gone) null else "https://example.invalid/${it.path}") }, failed = server == "no urls"))
    }

    /**
     * What a frame shows, as the fixture has it: file, spoken text, message, marker and caption. A file that doesn't load
     * is the frame's own part, which takes the message and [credit] then.
     */
    private fun shown(picture: Picture?, message: String?, city: City, credit: String): List<Any?> {
        val broken = picture?.path in brokenFiles
        if (picture == null || broken) return listOf("", "", if (broken) PictureText.UNAVAILABLE else message, null, credit)
        val spot = picture.spot(city)?.let { listOf(it.left, it.top).map(::hundredths) }
        return listOf(picture.path, PictureText.description(picture, city.name), "", spot, PictureText.caption(picture))
    }

    private fun JsonObject.frame() = listOf(string("picture"), string("alt"), string("message"), (this["marker"] as? JsonArray)?.map { hundredths(it.jsonPrimitive.double) }, string("caption"))

    /** Of a percent, far less than a pixel. The browser rounds the last digits its own way. */
    private fun hundredths(percent: Double) = Math.round(percent * 100) / 100.0

    @Test
    fun `cards with pictures and webcams`() {
        val servers = phase5["cards"].objects()
        servers.forEach { reply ->
            val server = reply.string("server")
            reply["cities"].objects().zip(picturedCities).forEach { (expected, row) ->
                val city = JsonObject(row + row.getValue("webcam").jsonObject).toCity()!!
                val where = "${city.name}, $server"
                val latest = when (val pictures = row.pictures(server)) {
                    is Part.Ready -> if (pictures.value.failed) Part.Failed else Part.Ready(pictures.value.rows.lastOrNull())
                    else -> Part.Failed
                }
                val card = cardPicture(latest)
                assertEquals(where, expected.frame(), shown(card.picture, card.message, city, ""))
                val block = expected.getValue("webcam") as? JsonObject
                val webcam = city.webcam
                assertEquals(where, block?.string("none")?.ifEmpty { null }, if (webcam is Webcam.None) WebcamText.NONE else null)
                assertEquals(where, block?.string("button").orEmpty(), if (webcam is Webcam.Found) WebcamText.OPEN else "")
                if (block == null || webcam !is Webcam.Found) return@forEach
                assertEquals(where, block.string("spoken"), "${WebcamText.OPEN}: ${webcam.name}")
                assertEquals(where, block.string("credit"), "${WebcamText.CREDIT} " + WebcamText.CREDIT_LINKS.joinToString(" - ") { it.first })
                assertEquals(where, block["links"].orEmpty().map { link -> link.jsonArray.map { it.jsonPrimitive.content } }, (listOf(webcam.name to webcam.page) + WebcamText.CREDIT_LINKS).map { it.toList() })
            }
        }
        assertEquals("every city, with every kind of failure", listOf(4, 4, 4), servers.map { it["cities"].objects().size })
    }

    @Test
    fun `the picture viewer and what is linked to it`() {
        var checked = 0
        phase5["histories"].objects().forEach { expected ->
            val row = picturedCities.single { it.text("id") == expected.text("city") }
            val city = row.toCity()!!
            val server = expected.string("server")
            val where = "${city.name} ${expected.string("period")} ${expected.string("source")}, $server"
            val range = expected.range(row)
            val pictures = when (val all = row.pictures(server)) {
                is Part.Ready -> Part.Ready(all.value.copy(rows = all.value.rows.filter { it.date in range.from..range.to }))
                else -> all
            }
            val content = historyContent(row.input(range, expected.source(), TemperatureUnit.C, pictures))
            assertEquals("$where dates", expected.texts("dates"), content.table.map { it.date.toString() })
            val steps = expected["steps"].objects()
            assertEquals("$where steps", steps.map { it.string("label") }, content.steps.map { it.label })
            assertEquals("$where opens on", expected.string("opens").toInt(), content.steps.indexOf(defaultStep(content.steps, pictures)))
            steps.zip(content.steps).forEach { (step, moment) ->
                val shown = viewer(content.steps, moment, pictures, todayIn(city.timezone, now))
                val at = "$where ${step.string("label")}"
                assertEquals(at, step.frame(), shown(shown.picture, shown.message, city, PictureText.CREDIT))
                assertEquals(at, step.string("older").toBoolean() to step.string("newer").toBoolean(), (shown.older != null) to (shown.newer != null))
                assertEquals(at, step.texts("point").map { it.toInt() }, listOf(if (moment.slot == Slot.DAY) 0 else 1, content.chart(SectionId.TEMPERATURE).dates.indexOf(moment.date)))
                assertEquals(at, step.texts("cells"), listOf(moment.date.toString(), moment.slot.key))
                // The button in the row is for dates with a picture.
                assertEquals(at, (pictures as? Part.Ready)?.value?.rows.orEmpty().any { it.date == moment.date }, content.table.single { it.date == moment.date }.hasPicture)
                checked++
            }
        }
        assertTrue("$checked steps", checked >= 40)
    }

    // --- Phase 6. What is sent and said is in EmailWritesTest and ChatTest, from the same rows. ---

    private val phase6 = fixture.getValue("phase6").jsonObject
    private val emailCities = phase6["cities"].cities()

    private fun JsonElement?.cities() = objects().map { FollowedCity(it.text("id")!!.toLong(), it.string("name")) }
    private fun unit(name: String) = TemperatureUnit.valueOf(name)

    @Test
    fun `alert lines`() {
        val alerts = phase6["alerts"].objects().map { it.toAlert()!! }
        val lines = phase6.getValue("alert_lines").jsonObject
        TemperatureUnit.entries.forEach { unit ->
            val expected = lines.getValue(unit.name).jsonArray.map { row -> row.jsonArray.map { it.jsonPrimitive.content } }
            assertEquals(expected, alerts.map { listOf(alertText(it.range, emailCities, unit), deleteAlertName(it.range, emailCities)) })
        }
        assertTrue(alerts.size >= 11)
    }

    @Test
    fun `new alerts are checked and converted`() {
        val rows = phase6["adds"].objects()
        rows.forEach { row ->
            val unit = unit(row.string("unit"))
            val metric = AlertMetric.of(row.string("metric"))
            val check = checkAlert(metric, row.string("min"), row.string("max"), unit)
            assertEquals("$row", row.texts("labels"), listOf("Min", "Max").map { "$it (${metric.unitLabel(unit)})" })
            assertEquals("$row", row.string("min_error") to row.string("max_error"), check.minError.orEmpty() to check.maxError.orEmpty())
            val sent = row["sent"].row()
            // The very same digits, so an alert made on either is the same.
            assertEquals("$row", sent?.let { it.getValue("min_value").jsonPrimitive.double to it.getValue("max_value").jsonPrimitive.double }, check.range)
        }
        assertEquals("every measure in both units", 10, rows.map { it.string("unit") to it.string("metric") }.toSet().size)
        assertEquals(phase6.getValue("full").jsonObject.string("message"), EmailText.LIMIT)
    }

    @Test
    fun `the email form as it opens`() {
        val rows = phase6["opens"].objects()
        rows.forEach { row ->
            val cities = row["cities"]?.cities() ?: emailCities
            val expected = row["form"].row()
            if (expected == null) {
                assertEquals("$row", if ("offline" in row) EmailText.LOAD_FAILED else EmailText.NOT_ALLOWED, row.string("status") + row.string("denied"))
                return@forEach
            }
            val form = EmailForm.of(row["stored"].row()?.toEmailSettings(), cities, "Europe/Paris")
            assertEquals("$row", listOf("enabled", "send_hour", "daily", "weekly", "weekly_day").map { expected.string(it) }, listOf(form.enabled, form.sendHour, form.daily, form.weekly, form.weeklyDay).map { "$it" })
            assertEquals("$row", expected.texts("ticked"), cities.filter { it.id in form.cityIds }.map { "${it.id}" })
            assertEquals("$row", if (cities.isEmpty()) EmailText.NO_CITIES else "", row.string("no_cities"))
        }
        assertEquals(11, rows.size)
    }

    private fun JsonElement?.row() = this as? JsonObject

    private fun JsonElement?.orEmpty(): JsonArray = this as? JsonArray ?: JsonArray(emptyList())

    /** A city's rows of a period, as the server would send them. */
    private fun JsonObject.input(range: DateRange, source: SourceChoice, unit: TemperatureUnit, pictures: Part<Pictures> = Part.NotOffered): HistoryInput {
        val city = toCity()!!
        fun <T> rows(key: String, map: (JsonObject) -> T?) =
            this[key].objects().filter { LocalDate.parse(it.string("local_date")) in range.from..range.to }.mapNotNull(map)
        val weather = Weather(
            air = Part.Ready(AirPeriod(rows("air") { it.toAir() })),
            sea = Part.Ready(rows("sea") { it.toSea() }),
            precipitation = Part.Ready(rows("precip") { it.toPrecipitation() }),
            sunshine = Part.Ready(rows("sunshine") { it.toSunshine() }),
            pictures = pictures,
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

    // --- The postcard (spec 0031) ---

    @Test
    fun postcards() {
        val part = fixture.getValue("postcard").jsonObject
        val rows = part["cities"].objects()
        val cities = rows.map { it.toCity()!! }
        val cards = part["cards"].objects()
        cards.forEach { expected ->
            val row = rows.single { it.text("id") == expected.text("city") }
            val city = row.toCity()!!
            val range = Period.WEEK.endingOn(todayIn(city.timezone, now))
            val unsigned = row.texts("unsigned")
            val pictures = row["pictures"].objects().map { it.toPicture()!! }.filter { it.date in range.from..range.to }
                .map { it.copy(address = if (it.path in unsigned) null else "https://example.invalid/${it.path}") }
            val loaded = HistoryRows(row["readings"].toReadings().filter { it.date in range.from..range.to }, Weather(pictures = Part.Ready(Pictures(pictures))))
            val step = Moment(LocalDate.parse(expected.string("date")), Slot.entries.single { it.key == expected.string("slot") })
            val card = postcard(loaded, expected.source(), unitOf(expected), step, city, shortName(city, cities))
            assertEquals("$expected", expected.string("picture"), card.picture?.path.orEmpty())
            val signed = card.picture?.address != null
            assertEquals("$expected", expected.string("signed").toBoolean(), signed)
            assertEquals(expected.texts("lines"), card.words(expected.string("line"), drawn = signed).all)
            assertEquals(expected.string("file"), card.fileName)
            assertEquals(expected.string("title"), card.title)
        }
        assertEquals("three sources in both units", 6, cards.map { it.string("source") to it.string("unit") }.toSet().size)
        assertTrue(cards.size >= 30)
    }

    @Test
    fun `the postcard has the website's colours`() {
        val style = File(System.getProperty("websiteStyle")!!).readText()
        fun tokens(name: String) = Regex("--postcard-$name:\\s*#([0-9a-f]{6})").findAll(style).map { 0xFF000000 or it.groupValues[1].toLong(16) }.toList()
        // Light, and then both of the website's dark blocks.
        val (light, dark) = PostcardColors.entries
        assertEquals(listOf(light.paper, dark.paper, dark.paper), tokens("paper"))
        assertEquals(listOf(light.ink, dark.ink, dark.ink), tokens("ink"))
        assertEquals(listOf(light.muted, dark.muted, dark.muted), tokens("muted"))
    }
}
