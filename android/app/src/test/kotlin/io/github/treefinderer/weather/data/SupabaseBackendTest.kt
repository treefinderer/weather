package io.github.treefinderer.weather.data

import io.github.treefinderer.weather.model.AirPeriod
import io.github.treefinderer.weather.model.AirReading
import io.github.treefinderer.weather.model.CardWeather
import io.github.treefinderer.weather.model.DailyPrecipitation
import io.github.treefinderer.weather.model.DailySunshine
import io.github.treefinderer.weather.model.Latest
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.SeaReading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.model.Weather
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.time.LocalDate

/** supabase-kt as this app sets it up, against mocked HTTP: sign-in, session and queries (criteria 5, 6 and 7). */
@OptIn(ExperimentalCoroutinesApi::class)
class SupabaseBackendTest {
    private val from = LocalDate.of(2025, 12, 30)
    private val to = LocalDate.of(2026, 12, 29)

    private class World(scope: TestScope, stored: String? = null) {
        private val dispatcher = StandardTestDispatcher(scope.testScheduler)
        val server = MockServer(dispatcher)
        val store = MemoryStore(stored)
        val backend = SupabaseBackend(server.engine, store.sessions, Instant::now, dispatcher, server.engine)
    }

    private fun live() = storedSession(Instant.now().plusSeconds(3000))
    private fun ended() = storedSession(Instant.now().minusSeconds(60))

    private suspend fun World.signIn(status: Int, body: String): SignInResult {
        server.respondTo = { json(body, status) }
        return backend.signIn("person@example.com", "Secret12345")
    }

    // --- Sign in ---

    @Test
    fun `sign-in keeps the session and sends one request`() = runTest {
        val world = World(this)
        assertEquals(SignInResult.Success, world.signIn(200, sessionJson()))
        assertNotNull(world.store.text)
        assertEquals(listOf("/auth/v1/token"), world.server.paths())
        assertFalse("Secret12345" in world.store.text!!)
    }

    @Test
    fun `sign-in errors`() = runTest {
        val world = World(this)
        val wrong = """{"code":400,"error_code":"invalid_credentials","msg":"Invalid login credentials"}"""
        assertEquals(SignInResult.WrongDetails, world.signIn(400, wrong))
        assertEquals(SignInResult.WrongDetails, world.signIn(400, """{"error":"invalid_grant","error_description":"Invalid login credentials"}"""))
        assertEquals(SignInResult.Unconfirmed, world.signIn(400, """{"code":400,"error_code":"email_not_confirmed","msg":"Email not confirmed"}"""))
        assertEquals(
            SignInResult.ServerError("Request rate limit reached"),
            world.signIn(429, """{"code":429,"error_code":"over_request_rate_limit","msg":"Request rate limit reached"}"""),
        )
        assertEquals(SignInResult.ServerError("Database error"), world.signIn(500, """{"code":500,"msg":"Database error"}"""))
        assertEquals(SignInResult.Unreachable, world.signIn(503, "<html>Service unavailable</html>"))
        assertNull(world.store.text)
    }

    @Test
    fun `no connection and no reply in 20 seconds are the same`() = runTest {
        val world = World(this)
        world.server.respondTo = { throw IOException("no route") }
        assertEquals(SignInResult.Unreachable, world.backend.signIn("a@b.c", "x"))
        world.server.respondTo = { awaitCancellation() }
        val start = currentTime
        assertEquals(SignInResult.Unreachable, world.backend.signIn("a@b.c", "x"))
        assertEquals(20_000, currentTime - start)
    }

    // --- Session ---

    @Test
    fun `restoring a session needs no network, even when it has ended`() = runTest {
        assertFalse(World(this).backend.restoreSession())
        assertFalse(World(this, "not a session").backend.restoreSession())
        listOf(live(), ended()).forEach { stored ->
            val world = World(this, stored)
            assertTrue(world.backend.restoreSession())
            assertEquals(emptyList<String>(), world.server.paths())
        }
    }

    /** The text version one of the app (commit a6dde04) wrote for a sign-in, with made-up tokens and a time long past. */
    private val versionOneSession = """{"access_token":"access-1","refresh_token":"refresh-1","provider_refresh_token":null,"provider_token":null,"expires_in":3600,"token_type":"bearer","user":{"app_metadata":null,"aud":"authenticated","confirmation_sent_at":null,"confirmed_at":null,"created_at":null,"email":"person@example.com","email_confirmed_at":null,"factors":[],"id":"11111111-2222-3333-4444-555555555555","identities":null,"last_sign_in_at":null,"phone":null,"role":null,"updated_at":null,"user_metadata":null,"phone_change_sent_at":null,"new_phone":null,"email_change_sent_at":null,"new_email":null,"invited_at":null,"recovery_sent_at":null,"phone_confirmed_at":null,"action_link":null,"is_anonymous":null,"is_sso_user":null,"banned_until":null,"deleted_at":null},"type":"","expiresAt":"2026-01-01T00:00:00Z"}"""

    @Test
    fun `a session stored by version one is still read`() = runTest {
        val world = World(this, versionOneSession)
        assertTrue(world.backend.restoreSession())
        world.server.respondTo = { if (it.isRefresh) json(sessionJson("access-2", "refresh-2")) else json("[]") }
        world.backend.account.cities().last()
        // It had ended, so its refresh token is what gets a new one.
        assertTrue(world.server.requests.first().isRefresh)
        assertEquals("Bearer access-2", world.server.requests.first { it.isRead }.headers[HttpHeaders.Authorization])
    }

    @Test
    fun `offline keeps the session`() = runTest {
        val world = World(this, ended())
        world.backend.restoreSession()
        world.server.respondTo = { throw IOException("offline") }
        assertEquals(Loaded.Failed, world.backend.account.cities().last())
        world.server.respondTo = { json("{}", 503) }
        assertEquals(Loaded.Failed, world.backend.account.cities().last())
        assertNotNull(world.store.text)

        // Back online, the same session is refreshed and used.
        world.server.respondTo = { if (it.isRefresh) json(sessionJson("access-2", "refresh-2")) else json("[]") }
        assertTrue(world.backend.account.cities().last() is Loaded.Success)
        assertTrue("refresh-2" in world.store.text!!)
    }

    @Test
    fun `an ended session is refreshed once for several requests`() = runTest {
        val world = World(this, ended())
        world.backend.restoreSession()
        world.server.respondTo = { if (it.isRefresh) json(sessionJson("access-2", "refresh-2")) else json("[]") }
        world.backend.account.cities().last()
        assertEquals(1, world.server.requests.count { it.isRefresh })
        val tokens = world.server.requests.filter { it.isRead }.map { it.headers[HttpHeaders.Authorization] }
        assertEquals("the list's three reads and the cards' three", List(6) { "Bearer access-2" }, tokens)
    }

    @Test
    fun `a rejected refresh token ends the session`() = runTest {
        val world = World(this, ended())
        world.backend.restoreSession()
        world.server.respondTo = { json("""{"code":400,"error_code":"refresh_token_not_found","msg":"Invalid Refresh Token"}""", 400) }
        assertEquals(Loaded.SessionEnded, world.backend.account.cities().last())
        assertNull(world.store.text)
        assertFalse(world.backend.restoreSession())
    }

    @Test
    fun `a refused access token is refreshed and the request sent again`() = runTest {
        val world = World(this, live())
        world.backend.restoreSession()
        world.server.respondTo = {
            when {
                it.isRefresh -> json(sessionJson("access-2", "refresh-2"))
                it.headers[HttpHeaders.Authorization] == "Bearer access-2" -> json("[]")
                else -> json("""{"code":"PGRST301","message":"JWT expired"}""", 401)
            }
        }
        assertTrue(world.backend.account.history(1, from, to).last() is Loaded.Success)
        assertEquals(1, world.server.requests.count { it.isRefresh })
    }

    @Test
    fun `sign-out is global`() = runTest {
        val world = World(this, live())
        world.backend.restoreSession()
        world.server.respondTo = { json("", 204) }
        world.backend.signOut()
        val request = world.server.requests.single()
        assertEquals("/auth/v1/logout", request.url.encodedPath)
        assertEquals("global", request.url.parameters["scope"])
        assertEquals("Bearer access-1", request.headers[HttpHeaders.Authorization])
        assertNull(world.store.text)
    }

    @Test
    fun `sign-out removes the session even when its request fails`() = runTest {
        val world = World(this, live())
        listOf<suspend () -> Nothing>({ throw IOException("offline") }, { awaitCancellation() }).forEach { failure ->
            world.store.text = live()
            world.backend.restoreSession()
            world.server.respondTo = { failure() }
            val signingOut = async { world.backend.signOut() }
            testScheduler.runCurrent()
            assertNull("off the disk before the reply", world.store.text)
            signingOut.await()
            assertNull(world.store.text)
            assertEquals(Loaded.SessionEnded, world.backend.account.cities().last())
        }
    }

    @Test
    fun `a sign-in made during a sign-out keeps its own session`() = runTest {
        val world = World(this, ended())
        world.backend.restoreSession()
        world.server.respondTo = {
            when {
                it.isRefresh -> { delay(3_000); json(sessionJson("old-2", "old-refresh-2")) }
                it.url.encodedPath.endsWith("/token") -> json(sessionJson("new-1", "new-refresh-1"))
                it.isRead -> json("[]")
                else -> json("", 204)
            }
        }
        val signingOut = async { world.backend.signOut() }
        testScheduler.runCurrent()
        assertEquals(SignInResult.Success, world.backend.signIn("other@example.com", "Secret12345"))
        signingOut.await()

        val signedOut = world.server.requests.filter { it.url.encodedPath.endsWith("/logout") }.map { it.headers[HttpHeaders.Authorization] }
        assertEquals("only the old session", listOf("Bearer old-2"), signedOut)
        assertTrue("new-refresh-1" in world.store.text.orEmpty())
        assertTrue(world.backend.account.cities().last() is Loaded.Success)
        assertEquals("Bearer new-1", world.server.requests.last().headers[HttpHeaders.Authorization])
    }

    @Test
    fun `a sign-out the server no longer knows leaves a waiting sign-in alone`() = runTest {
        val world = World(this, live())
        world.backend.restoreSession()
        world.server.respondTo = {
            when {
                it.url.encodedPath.endsWith("/token") -> json(sessionJson("new-1", "new-refresh-1"))
                it.isRead -> json("[]")
                else -> { delay(1_000); json("""{"code":403,"error_code":"session_not_found","msg":"Session not found"}""", 403) }
            }
        }
        val signingOut = async { world.backend.signOut() }
        testScheduler.runCurrent()
        assertEquals(SignInResult.Success, world.backend.signIn("other@example.com", "Secret12345"))
        signingOut.await()
        testScheduler.advanceUntilIdle()
        assertTrue("new-refresh-1" in world.store.text.orEmpty())
        assertTrue(world.backend.account.cities().last() is Loaded.Success)
    }

    @Test
    fun `a sign-out without replies holds up a sign-in for 10 seconds, outside its own 20`() = runTest {
        listOf(live(), ended()).forEach { stored ->
            val world = World(this, stored)
            world.backend.restoreSession()
            world.server.respondTo = {
                if (it.url.parameters["grant_type"] == "password") { delay(15_000); json(sessionJson("new-1", "new-refresh-1")) } else awaitCancellation()
            }
            val start = currentTime
            val signingOut = async { world.backend.signOut() }
            testScheduler.runCurrent()
            assertEquals(SignInResult.Success, world.backend.signIn("other@example.com", "Secret12345"))
            assertEquals(25_000, currentTime - start)
            signingOut.await()
            assertTrue("new-refresh-1" in world.store.text.orEmpty())
        }
    }

    @Test
    fun `a refresh that ends during a sign-out isn't stored`() = runTest {
        val world = World(this, ended())
        world.backend.restoreSession()
        world.server.respondTo = {
            when {
                it.isRefresh -> { delay(3_000); json(sessionJson("access-2", "refresh-2")) }
                it.url.encodedPath.endsWith("/logout") -> { delay(5_000); json("", 204) }
                else -> json("[]")
            }
        }
        val load = async { world.backend.account.history(1, from, to).last() }
        testScheduler.runCurrent()
        load.cancel()
        val signingOut = async { world.backend.signOut() }
        testScheduler.advanceTimeBy(5_000)
        assertEquals("the sign-out is waiting for its reply", "/auth/v1/logout", world.server.paths().last())
        assertNull(world.store.text)
        signingOut.await()
        assertNull(world.store.text)
    }

    @Test
    fun `requests waiting for one refresh share its failure, and a later one tries again`() = runTest {
        val world = World(this, ended())
        world.backend.restoreSession()
        world.server.respondTo = { awaitCancellation() }
        assertEquals(Loaded.Failed, world.backend.account.cities().last())
        assertEquals(20_000, currentTime)
        assertEquals(1, world.server.requests.size)

        world.server.respondTo = { if (it.isRefresh) json(sessionJson("access-2", "refresh-2")) else json("[]") }
        assertTrue(world.backend.account.cities().last() is Loaded.Success)
        assertEquals(2, world.server.requests.count { it.isRefresh })
    }

    // --- Queries ---

    @Test
    fun `the city list's requests match the spec`() = runTest {
        val world = World(this, live())
        world.backend.restoreSession()
        world.server.respondTo = {
            when (it.url.encodedPath.substringAfterLast('/')) {
                "profiles" -> json("""[{"unit":"F"}]""")
                "user_cities" -> json(
                    """[{"city_id":2,"added_at":"2026-11-01T00:00:00Z","cities":{"id":2,"name":"Oslo","admin1":"Oslo","country":"Norway","lat":59.9,"lon":10.7,"timezone":"Europe/Oslo"}},
                        {"city_id":1,"added_at":"2026-11-02T00:00:00Z","cities":{"id":1,"name":"Lisbon","admin1":null,"country":"Portugal","lat":38.7,"lon":-9.1,"timezone":"Europe/Lisbon"}}]""",
                )
                else -> json("""[{"city_id":2,"source":"open-meteo","slot":"day","local_date":"2026-12-29","temperature_c":4,"weather_code":"3"}]""")
            }
        }
        val list = (world.backend.account.cities().last() as Loaded.Success).value
        assertEquals(TemperatureUnit.F, list.unit)
        assertEquals(listOf("Oslo, Oslo, Norway", "Lisbon, Portugal"), list.cities.map { it.city.place })
        assertEquals(listOf(4.0), list.cities[0].latest.map { it.temperatureC })
        assertTrue(list.cities[1].latest.isEmpty())

        val byTable = world.server.requests.associateBy { it.url.encodedPath }
        assertEquals(
            setOf("profiles", "user_cities", "latest_readings", "latest_air_quality", "latest_sea_temperature", "latest_sunshine").map { "/rest/v1/$it" }.toSet(),
            byTable.keys,
        )
        assertEquals("city_id,$AIR", byTable.getValue("/rest/v1/latest_air_quality").url.parameters["select"])
        assertEquals("city_id,$SEA", byTable.getValue("/rest/v1/latest_sea_temperature").url.parameters["select"])
        assertEquals("city_id,$SUNSHINE", byTable.getValue("/rest/v1/latest_sunshine").url.parameters["select"])
        byTable.getValue("/rest/v1/profiles").url.parameters.let {
            assertEquals("unit", it["select"])
            assertEquals("eq.$USER", it["id"])
        }
        byTable.getValue("/rest/v1/user_cities").url.parameters.let {
            assertEquals("city_id,added_at,cities(id,name,admin1,country,lat,lon,timezone)", it["select"])
            assertEquals("eq.$USER", it["user_id"])
            assertTrue(it["order"]!!.startsWith("added_at.asc"))
        }
        assertEquals("city_id,$COLUMNS", byTable.getValue("/rest/v1/latest_readings").url.parameters["select"])
        assertOnlyReads(world)
    }

    @Test
    fun `a failed or missing unit means Celsius, and a failed list is a failure`() = runTest {
        val world = World(this, live())
        world.backend.restoreSession()
        world.server.respondTo = { if ("profiles" in it.url.encodedPath) json("{}", 500) else json("[]") }
        suspend fun list() = (world.backend.account.cities().last() as Loaded.Success).value
        assertEquals(TemperatureUnit.C to false, list().run { unit to unitRead })
        world.server.respondTo = { json("[]") }
        assertEquals(TemperatureUnit.C to true, list().run { unit to unitRead })
        world.server.respondTo = { if ("latest_readings" in it.url.encodedPath) json("{}", 500) else json("[]") }
        assertEquals(Loaded.Failed, world.backend.account.cities().last())
    }

    @Test
    fun `a year of 1460 rows takes two requests`() = runTest {
        val world = World(this, live())
        world.backend.restoreSession()
        val rows = (0L until 365).flatMap { back ->
            Provider.entries.flatMap { source ->
                listOf("day", "night").map { """{"source":"${source.key}","slot":"$it","local_date":"${to.minusDays(back)}","temperature_c":1.5}""" }
            }
        }
        world.server.respondTo = {
            val offset = it.url.parameters["offset"]!!.toInt()
            if (it.table != "readings") json("[]") else json(rows.drop(offset).take(it.url.parameters["limit"]!!.toInt()).joinToString(",", "[", "]"))
        }
        val readings = (world.backend.account.history(7, from, to).last() as Loaded.Success).value.readings
        assertEquals(1460, readings.size)
        assertEquals(365, readings.map { it.date }.distinct().size)

        assertEquals(listOf("0", "1000"), world.server.requests.filter { it.table == "readings" }.map { it.url.parameters["offset"] })
        world.server.requests.first().url.let {
            assertEquals("/rest/v1/readings", it.encodedPath)
            assertEquals(COLUMNS, it.parameters["select"])
            assertEquals("eq.7", it.parameters["city_id"])
            assertEquals(listOf("gte.2025-12-30", "lte.2026-12-29"), it.parameters.getAll("local_date"))
            assertEquals(listOf("local_date.desc", "source.asc", "slot.asc"), it.parameters["order"]!!.split(",").map { o -> o.removeSuffix(".nullslast") })
            assertEquals("1000", it.parameters["limit"])
        }
        assertOnlyReads(world)
    }

    @Test
    fun `paging stops after 10 full pages`() = runTest {
        val world = World(this, live())
        world.backend.restoreSession()
        val page = List(1000) { """{"source":"open-meteo","slot":"day","local_date":"2026-12-29"}""" }.joinToString(",", "[", "]")
        world.server.respondTo = { json(page) }
        world.backend.account.history(7, from, to).last()
        assertEquals(PERIOD_TABLES.associateWith { 10 }, world.server.requests.groupingBy { it.table }.eachCount())
    }

    @Test
    fun `the optional reads of a history match the spec, and start after the readings`() = runTest {
        val world = World(this, live())
        world.backend.restoreSession()
        world.server.respondTo = {
            when (it.table) {
                "readings" -> { delay(1_000); json("[]") }
                "air_quality" -> json("""[{"local_date":"2026-12-29","slot":"day","european_aqi":32,"pm2_5_ugm3":8.4,"uv_index":2,"alder_pollen":null,"birch_pollen":0,"grass_pollen":3}]""")
                "sea_temperature" -> json("""[{"local_date":"2026-12-29","slot":"night","sea_surface_temperature_c":null}]""")
                "daily_precip" -> json("""[{"local_date":"2026-12-28","precip_mm":1.5,"snow_cm":0}]""")
                else -> json("""[{"local_date":"2026-12-28","sunshine_s":120}]""")
            }
        }
        val replies = async { world.backend.account.history(7, from, to).toList() }
        testScheduler.advanceTimeBy(999)
        assertEquals(listOf("readings"), world.server.requests.map { it.table })
        val steps = replies.await().map { (it as Loaded.Success).value.weather }
        assertEquals("the readings first, then each part", Weather(), steps.first())
        assertEquals(5, steps.size)
        assertEquals(
            Weather(
                Part.Ready(AirPeriod(listOf(AirReading(Slot.DAY, to, 32.0, 8.4, 2.0, null, 0.0, 3.0)))),
                Part.Ready(listOf(SeaReading(Slot.NIGHT, to, null))),
                Part.Ready(listOf(DailyPrecipitation(to.minusDays(1), 1.5, 0.0))),
                Part.Ready(listOf(DailySunshine(to.minusDays(1), 120.0))),
            ),
            steps.last(),
        )
        val sent = world.server.requests.drop(1).associate { it.table to it.url.parameters }
        assertEquals(
            mapOf(
                "air_quality" to listOf(AIR, "local_date.desc,slot.asc"), "sea_temperature" to listOf(SEA, "local_date.desc,slot.asc"),
                "daily_precip" to listOf("local_date,precip_mm,snow_cm", "local_date.desc"), "daily_sunshine" to listOf(SUNSHINE, "local_date.desc"),
            ),
            sent.mapValues { (_, it) -> listOf(it["select"], it["order"]?.replace(".nullslast", "")) },
        )
        sent.values.forEach {
            assertEquals("eq.7", it["city_id"])
            assertEquals(listOf("gte.2025-12-30", "lte.2026-12-29"), it.getAll("local_date"))
            assertEquals(listOf("0", "1000"), listOf(it["offset"], it["limit"]))
        }
        assertOnlyReads(world)
    }

    /** Comparing (spec 0029, phase 2): the same reads for another city, beside the first. */
    @Test
    fun `two cities' histories load side by side, and one failing leaves the other`() = runTest {
        val world = World(this, ended())
        world.backend.restoreSession()
        world.server.respondTo = {
            when {
                it.isRefresh -> { delay(100); json(sessionJson("access-2", "refresh-2")) }
                it.url.parameters["city_id"] == "eq.8" -> json("{}", 500)
                it.table == "readings" -> json("""[{"source":"open-meteo","slot":"day","local_date":"2026-12-29","temperature_c":4}]""")
                else -> json("[]")
            }
        }
        val main = async { world.backend.account.history(7, from, to).toList() }
        val second = async { world.backend.account.history(8, from, to).toList() }
        assertEquals(4.0, (main.await().last() as Loaded.Success).value.readings.single().temperatureC!!, 0.0)
        assertEquals("no part is asked for without the readings", listOf(Loaded.Failed), second.await())
        assertEquals("one refresh for both", 1, world.server.requests.count { it.isRefresh })
        val reads = world.server.requests.filterNot { it.isRefresh }.groupBy({ it.url.parameters["city_id"] }, { it.table })
        assertEquals(listOf("readings"), reads["eq.8"])
        assertEquals(setOf("readings", "air_quality", "sea_temperature", "daily_precip", "daily_sunshine"), reads.getValue("eq.7").toSet())
        world.server.requests.filterNot { it.isRefresh }.forEach { assertTrue(it.isRead) }
    }

    @Test
    fun `each optional read fails on its own`() = runTest {
        val world = World(this, live())
        world.backend.restoreSession()
        val parts = mapOf<String, (Weather) -> Part<*>>(
            "air_quality" to { it.air }, "sea_temperature" to { it.sea }, "daily_precip" to { it.precipitation }, "daily_sunshine" to { it.sunshine },
        )
        suspend fun check(expected: Part<*>, table: String, reply: suspend MockRequestHandleScope.() -> HttpResponseData) {
            world.server.respondTo = { if (it.table == table) reply() else json("[]") }
            val weather = (world.backend.account.history(7, from, to).last() as Loaded.Success).value.weather
            parts.forEach { (name, part) -> if (name == table) assertEquals(name, expected, part(weather)) else assertTrue(name, part(weather) is Part.Ready) }
        }
        parts.keys.forEach { table ->
            check(Part.Failed, table) { json("{}", 500) }
            check(Part.Failed, table) { throw IOException("offline") }
            check(Part.Failed, table) { awaitCancellation() }
            check(Part.NotOffered, table) { json("""{"code":"PGRST205","message":"Could not find the table"}""", 404) }
            check(Part.NotOffered, table) { json("""{"code":"42P01","message":"relation does not exist"}""", 404) }
        }
    }

    @Test
    fun `a card's optional reads fail on their own, and a city without a row has none`() = runTest {
        val world = World(this, live())
        world.backend.restoreSession()
        val cities = """[{"city_id":2,"cities":{"id":2,"name":"Oslo","country":"Norway","lat":59.9}},{"city_id":1,"cities":{"id":1,"name":"Lisbon","country":"Portugal","lat":38.7}}]"""
        world.server.respondTo = {
            when (it.table) {
                "user_cities" -> json(cities)
                "latest_air_quality" -> json("{}", 500)
                "latest_sea_temperature" -> json("""[{"city_id":1,"slot":"day","local_date":"2026-12-29","sea_surface_temperature_c":16.2}]""")
                else -> json("[]")
            }
        }
        val list = (world.backend.account.cities().last() as Loaded.Success).value.cities.map { it.weather }
        assertEquals(CardWeather(null, Latest(null), Latest(null)), list[0])
        assertEquals(CardWeather(null, Latest(SeaReading(Slot.DAY, to, 16.2)), Latest(null)), list[1])
    }

    @Test
    fun `optional reads don't refresh a session on their own`() = runTest {
        val world = World(this, ended())
        world.backend.restoreSession()
        world.server.respondTo = { if (it.isRefresh) json("{}", 503) else json("[]") }
        assertEquals(listOf(Loaded.Failed), world.backend.account.history(7, from, to).toList())
        assertEquals("one refresh, and no read without a session", listOf("token"), world.server.requests.map { it.table })

        world.server.respondTo = { if (it.isRefresh) json(sessionJson("access-2", "refresh-2")) else json("[]") }
        assertTrue(world.backend.account.history(7, from, to).last() is Loaded.Success)
        assertEquals(2, world.server.requests.count { it.isRefresh })
    }

    private val HttpRequestData.table get() = url.encodedPath.substringAfterLast('/')

    private fun assertOnlyReads(world: World) = world.server.requests.forEach {
        assertTrue("${it.method} ${it.url}", it.isRead && "/rpc/" !in it.url.encodedPath)
    }

    private companion object {
        val PERIOD_TABLES = listOf("readings", "air_quality", "sea_temperature", "daily_precip", "daily_sunshine")
        const val AIR = "local_date,slot,european_aqi,pm2_5_ugm3,uv_index,alder_pollen,birch_pollen,grass_pollen"
        const val SEA = "local_date,slot,sea_surface_temperature_c"
        const val SUNSHINE = "local_date,sunshine_s"
        const val COLUMNS = "source,slot,local_date,temperature_c,feels_like_c,humidity_pct,wind_speed_ms,precipitation_mm,weather_code"
    }
}
