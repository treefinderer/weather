package io.github.treefinderer.weather.data

import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.TemperatureUnit
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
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
        val backend = SupabaseBackend(server.engine, store.sessions, Instant::now, dispatcher)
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

    @Test
    fun `offline keeps the session`() = runTest {
        val world = World(this, ended())
        world.backend.restoreSession()
        world.server.respondTo = { throw IOException("offline") }
        assertEquals(Loaded.Failed, world.backend.account.cities())
        world.server.respondTo = { json("{}", 503) }
        assertEquals(Loaded.Failed, world.backend.account.cities())
        assertNotNull(world.store.text)

        // Back online, the same session is refreshed and used.
        world.server.respondTo = { if (it.isRefresh) json(sessionJson("access-2", "refresh-2")) else json("[]") }
        assertTrue(world.backend.account.cities() is Loaded.Success)
        assertTrue("refresh-2" in world.store.text!!)
    }

    @Test
    fun `an ended session is refreshed once for several requests`() = runTest {
        val world = World(this, ended())
        world.backend.restoreSession()
        world.server.respondTo = { if (it.isRefresh) json(sessionJson("access-2", "refresh-2")) else json("[]") }
        world.backend.account.cities()
        assertEquals(1, world.server.requests.count { it.isRefresh })
        val tokens = world.server.requests.filter { it.isRead }.map { it.headers[HttpHeaders.Authorization] }
        assertEquals(List(3) { "Bearer access-2" }, tokens)
    }

    @Test
    fun `a rejected refresh token ends the session`() = runTest {
        val world = World(this, ended())
        world.backend.restoreSession()
        world.server.respondTo = { json("""{"code":400,"error_code":"refresh_token_not_found","msg":"Invalid Refresh Token"}""", 400) }
        assertEquals(Loaded.SessionEnded, world.backend.account.cities())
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
        assertEquals(Loaded.Success(emptyList<Any>()), world.backend.account.history(1, from, to))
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
            assertEquals(Loaded.SessionEnded, world.backend.account.cities())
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
        assertTrue(world.backend.account.cities() is Loaded.Success)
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
        assertTrue(world.backend.account.cities() is Loaded.Success)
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
        val load = async { world.backend.account.history(1, from, to) }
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
        assertEquals(Loaded.Failed, world.backend.account.cities())
        assertEquals(20_000, currentTime)
        assertEquals(1, world.server.requests.size)

        world.server.respondTo = { if (it.isRefresh) json(sessionJson("access-2", "refresh-2")) else json("[]") }
        assertTrue(world.backend.account.cities() is Loaded.Success)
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
        val list = (world.backend.account.cities() as Loaded.Success).value
        assertEquals(TemperatureUnit.F, list.unit)
        assertEquals(listOf("Oslo, Oslo, Norway", "Lisbon, Portugal"), list.cities.map { it.city.place })
        assertEquals(listOf(4.0), list.cities[0].latest.map { it.temperatureC })
        assertTrue(list.cities[1].latest.isEmpty())

        val byTable = world.server.requests.associateBy { it.url.encodedPath }
        assertEquals(setOf("/rest/v1/profiles", "/rest/v1/user_cities", "/rest/v1/latest_readings"), byTable.keys)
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
        assertEquals(TemperatureUnit.C, (world.backend.account.cities() as Loaded.Success).value.unit)
        world.server.respondTo = { if ("latest_readings" in it.url.encodedPath) json("{}", 500) else json("[]") }
        assertEquals(Loaded.Failed, world.backend.account.cities())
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
            json(rows.drop(offset).take(it.url.parameters["limit"]!!.toInt()).joinToString(",", "[", "]"))
        }
        val readings = (world.backend.account.history(7, from, to) as Loaded.Success).value
        assertEquals(1460, readings.size)
        assertEquals(365, readings.map { it.date }.distinct().size)

        assertEquals(listOf("0", "1000"), world.server.requests.map { it.url.parameters["offset"] })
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
        world.backend.account.history(7, from, to)
        assertEquals(10, world.server.requests.size)
    }

    private fun assertOnlyReads(world: World) = world.server.requests.forEach {
        assertTrue("${it.method} ${it.url}", it.isRead && "/rpc/" !in it.url.encodedPath)
    }

    private companion object {
        const val COLUMNS = "source,slot,local_date,temperature_c,feels_like_c,humidity_pct,wind_speed_ms,precipitation_mm,weather_code"
    }
}
