package io.github.treefinderer.weather.data

import io.github.treefinderer.weather.model.AirPeriod
import io.github.treefinderer.weather.model.AirReading
import io.github.treefinderer.weather.model.CardWeather
import io.github.treefinderer.weather.model.DailyPrecipitation
import io.github.treefinderer.weather.model.DailySunshine
import io.github.treefinderer.weather.model.Latest
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Picture
import io.github.treefinderer.weather.model.Pictures
import io.github.treefinderer.weather.model.SeaReading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.model.Weather
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DemoRepositoryTest {
    private val day = LocalDate.of(2026, 12, 29)
    private val summary = """{"cities":[{"id":5,"name":"Oslo","admin1":"Oslo","country":"Norway","timezone":"Europe/Oslo","webcam_id":3,
        "readings":[{"source":"met-norway","slot":"night","local_date":"2026-12-29","temperature_c":-3,"weather_code":"cloudy","extra":{}}],
        "air":null}],"generated":1}"""

    private fun TestScope.server() = MockServer(StandardTestDispatcher(testScheduler))

    @Test
    fun `only GETs to the demo function, with only the anon key`() = runTest {
        val server = server()
        val demo = DemoRepository(server.engine)
        server.respondTo = { json(if ("city" in it.url.parameters) """{"readings":[],"pictures":[]}""" else summary) }
        val list = (demo.cities().single() as Loaded.Success).value
        assertEquals(TemperatureUnit.C, list.unit)
        assertEquals(-3.0, list.cities.single().latest.single().temperatureC!!, 0.0)
        assertTrue(demo.history(5, day.minusDays(29), day).single() is Loaded.Success)

        assertEquals(listOf("/functions/v1/demo", "/functions/v1/demo"), server.paths())
        assertEquals("city=5&from=2026-11-30&to=2026-12-29", server.requests[1].url.encodedQuery)
        server.requests.forEach {
            assertEquals(HttpMethod.Get, it.method)
            assertEquals(SupabaseConfig.ANON_KEY, it.headers["apikey"])
            assertNull(it.headers[HttpHeaders.Authorization])
        }
    }

    @Test
    fun `an unusable summary is a failure`() = runTest {
        val server = server()
        val demo = DemoRepository(server.engine)
        listOf(200 to """{"cities":[]}""", 200 to "[]", 200 to "not json", 503 to summary).forEach { (status, body) ->
            server.respondTo = { json(body, status) }
            assertEquals("$status $body", Loaded.Failed, demo.cities().single())
        }
        server.respondTo = { throw IOException("offline") }
        assertEquals(Loaded.Failed, demo.cities().single())
        server.respondTo = { awaitCancellation() }
        assertEquals(Loaded.Failed, demo.cities().single())
        assertEquals(20_000, currentTime)
    }

    @Test
    fun `404 means the city is gone and other errors are failures`() = runTest {
        val server = server()
        val demo = DemoRepository(server.engine)
        server.respondTo = { json("{}", 404) }
        assertEquals(Loaded.Gone, demo.history(5, day, day).single())
        listOf(400, 502, 503).forEach { status ->
            server.respondTo = { json("{}", status) }
            assertEquals(Loaded.Failed, demo.history(5, day, day).single())
        }
    }

    /** Comparing (spec 0029, phase 2). */
    @Test
    fun `a second city is one more request, and its 404 leaves the first alone`() = runTest {
        val server = server()
        val demo = DemoRepository(server.engine)
        server.respondTo = {
            if (it.url.parameters["city"] == "5") json("""{"readings":[],"air":[],"precip":[{"local_date":"2026-12-28","precip_mm":1,"snow_cm":0}]}""") else json("{}", 404)
        }
        val main = async { demo.history(5, day.minusDays(6), day).single() }
        val second = async { demo.history(6, day.minusDays(6), day).single() }
        assertTrue((main.await() as Loaded.Success).value.weather.precipitation is Part.Ready)
        assertEquals(Loaded.Gone, second.await())
        assertEquals(setOf("city=5&from=2026-12-23&to=2026-12-29", "city=6&from=2026-12-23&to=2026-12-29"), server.requests.map { it.url.encodedQuery }.toSet())
        assertEquals(2, server.requests.size)
        server.requests.forEach { assertEquals(HttpMethod.Get, it.method) }
    }

    @Test
    fun `the optional parts of a history, and what a missing or null one means`() = runTest {
        val server = server()
        val demo = DemoRepository(server.engine)
        suspend fun weather(fields: String): Weather {
            server.respondTo = { json("""{"readings":[]$fields}""") }
            return (demo.history(5, day, day).single() as Loaded.Success).value.weather
        }
        val all = weather(
            ""","air":[{"slot":"day","local_date":"2026-12-29","european_aqi":32,"pm2_5_ugm3":8.4,"uv_index":1.5,"birch_pollen":240}],
                "sea":[{"slot":"night","local_date":"2026-12-29","sea_surface_temperature_c":7.6}],
                "precip":[{"local_date":"2026-12-28","precip_mm":1.25,"snow_cm":null}],"sunshine":[{"local_date":"2026-12-28","sunshine_s":3600}],
                "pictures":[{"slot":"night","local_date":"2026-12-28","layer":"Brightness_Temp","bbox":[58,8,61,13],"url":"https://example.com/a?token=1"},
                    {"slot":"day","local_date":"2026-12-28","layer":"TrueColor","bbox":null,"url":"http://example.com/b"},{"slot":"day","local_date":"x"}]""",
        )
        assertEquals(
            Weather(
                Part.Ready(AirPeriod(listOf(AirReading(Slot.DAY, day, 32.0, 8.4, 1.5, null, 240.0, null)))),
                Part.Ready(listOf(SeaReading(Slot.NIGHT, day, 7.6))),
                Part.Ready(listOf(DailyPrecipitation(day.minusDays(1), 1.25, null))),
                Part.Ready(listOf(DailySunshine(day.minusDays(1), 3600.0))),
                // The reply has no file names, so the pictures get names of their own, with the city in them.
                Part.Ready(Pictures(listOf(
                    Picture(Slot.NIGHT, day.minusDays(1), "Brightness_Temp", listOf(58.0, 8.0, 61.0, 13.0), "demo/5/2026-12-28/night", "https://example.com/a?token=1"),
                    Picture(Slot.DAY, day.minusDays(1), "TrueColor", null, "demo/5/2026-12-28/day", null),
                ))),
            ),
            all,
        )
        val missing = Weather(Part.Failed, Part.NotOffered, Part.NotOffered, Part.NotOffered, Part.Ready(Pictures(emptyList())))
        assertEquals(missing, weather(""))
        assertEquals(missing, weather(""","air":null,"sea":null,"precip":null,"sunshine":null"""))
    }

    @Test
    fun `the optional rows of a card, and what a missing or null one means`() = runTest {
        val server = server()
        val demo = DemoRepository(server.engine)
        suspend fun card(fields: String): CardWeather {
            server.respondTo = { json("""{"cities":[{"id":5,"name":"Oslo","country":"Norway","lat":59.9,"timezone":"Europe/Oslo","readings":[]$fields}]}""") }
            return (demo.cities().single() as Loaded.Success).value.cities.single().also { assertEquals(59.9, it.city.lat) }.weather
        }
        assertEquals(CardWeather(picture = Part.Ready(null)), card(""))
        assertEquals(CardWeather(Latest(null), Latest(null), Latest(null), Part.Ready(null)), card(""","air":null,"sea":null,"sunshine":null,"picture":null"""))
        assertEquals(
            CardWeather(
                Latest(null), Latest(null), Latest(DailySunshine(day, 60.0)),
                Part.Ready(Picture(Slot.DAY, day, "TrueColor", listOf(58.0, 8.0, 61.0, 13.0), "demo/5/2026-12-29/day", "https://example.com/a")),
            ),
            card(""","air":null,"sea":null,"sunshine":{"local_date":"2026-12-29","sunshine_s":60},
                "picture":{"slot":"day","local_date":"2026-12-29","layer":"TrueColor","bbox":[58,8,61,13],"url":"https://example.com/a"}"""),
        )
    }
}
