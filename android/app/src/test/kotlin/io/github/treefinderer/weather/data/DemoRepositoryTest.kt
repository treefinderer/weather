package io.github.treefinderer.weather.data

import io.github.treefinderer.weather.model.TemperatureUnit
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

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
        val list = (demo.cities() as Loaded.Success).value
        assertEquals(TemperatureUnit.C, list.unit)
        assertEquals(-3.0, list.cities.single().latest.single().temperatureC!!, 0.0)
        assertTrue(demo.history(5, day.minusDays(29), day) is Loaded.Success)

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
            assertEquals("$status $body", Loaded.Failed, demo.cities())
        }
        server.respondTo = { throw IOException("offline") }
        assertEquals(Loaded.Failed, demo.cities())
        server.respondTo = { awaitCancellation() }
        assertEquals(Loaded.Failed, demo.cities())
        assertEquals(20_000, currentTime)
    }

    @Test
    fun `404 means the city is gone and other errors are failures`() = runTest {
        val server = server()
        val demo = DemoRepository(server.engine)
        server.respondTo = { json("{}", 404) }
        assertEquals(Loaded.Gone, demo.history(5, day, day))
        listOf(400, 502, 503).forEach { status ->
            server.respondTo = { json("{}", status) }
            assertEquals(Loaded.Failed, demo.history(5, day, day))
        }
    }
}
