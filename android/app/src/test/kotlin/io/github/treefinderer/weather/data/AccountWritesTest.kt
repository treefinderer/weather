package io.github.treefinderer.weather.data

import io.github.treefinderer.weather.FakePictures
import io.github.treefinderer.weather.calc.AccountText
import io.github.treefinderer.weather.calc.CityText
import io.github.treefinderer.weather.model.AirReading
import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.Latest
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.TemperatureUnit
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.OutgoingContent
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.PrintStream
import java.net.ConnectException
import java.net.UnknownHostException
import java.time.Instant
import java.time.LocalDate
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val EMAIL = "test@example.com"
private const val OLD = "Abcdefghi1"
private const val NEW = "Abcdefghi2"

/**
 * Every request that changes something, against mocked HTTP only (spec 0029, criteria 8 and 9). Expected messages and
 * payloads come from the shared fixture, which was taken from the website.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountWritesTest {
    private val fixture = parseJson(File(System.getProperty("parityFixture")!!).readText()).jsonObject.getValue("phase4").jsonObject
    private val oslo = City(3143244, "Oslo", "Oslo", "Norway", "Europe/Oslo", 59.91273)
    private val places = (fixture["searches"].objects()[0].getValue("reply")).toPlaces()
    private val paris = places[0]

    private class World(scope: TestScope, stored: String? = storedSession(Instant.now().plusSeconds(3000))) {
        private val dispatcher = StandardTestDispatcher(scope.testScheduler)
        val server = MockServer(dispatcher)
        val store = MemoryStore(stored)
        val backend = SupabaseBackend(server.engine, store.sessions, Instant::now, dispatcher, server.engine, FakePictures())
        val account get() = backend.account
        val writes get() = server.requests.filterNot { it.isRead || it.isRefresh || it.path == "auth/v1/logout" }
        fun answer(reply: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) { server.respondTo = reply }
    }

    private suspend fun TestScope.open() = World(this).also { it.backend.restoreSession() }

    /** The reply a fixture's 'error' stands for. */
    private fun MockRequestHandleScope.reply(error: Any?, success: String = ""): HttpResponseData = when {
        error == null || error is JsonNull -> json(success, if (success.isEmpty()) 204 else 200)
        error is JsonObject -> json(error.toString(), error.long("status")!!.toInt())
        else -> throw UnknownHostException("offline")
    }

    private fun JsonObject.message() = getValue("message").jsonPrimitive.content

    private fun WriteResult.text() = when (this) {
        is WriteResult.Success -> message
        is WriteResult.Failed -> message
        else -> "$this"
    }

    /** Method, address and body, with everything the server acts on. */
    private fun World.assertSent(method: HttpMethod, path: String, query: Map<String, String>, token: String, body: String?, prefer: String? = null) {
        val request = writes.single()
        assertEquals(method, request.method)
        assertEquals("https://fwgrmuchypcbhjzrifml.supabase.co/$path", "${request.url.protocol.name}://${request.url.host}/${request.path}")
        assertEquals(query, request.url.parameters.entries().associate { it.key to it.value.single() })
        assertEquals(listOf("Bearer $token"), request.headers.getAll(HttpHeaders.Authorization))
        assertEquals(listOf(SupabaseConfig.ANON_KEY), request.headers.getAll("apikey"))
        assertEquals(prefer, request.headers["Prefer"])
        if (body == null) assertEquals("", request.text) else {
            assertEquals("application/json", request.body.contentType.toString())
            assertEquals(parseJson(body), parseJson(request.text))
        }
    }

    // --- What counts as sent ---

    @Test
    fun `a gateway without an answer leaves the outcome open`() = runTest {
        (listOf(408) + (502..504) + (520..527)).forEach { status ->
            val world = open()
            world.answer { json("", status) }
            assertTrue("$status", world.account.write(Change.SetUnit(TemperatureUnit.F)) is WriteResult.Unknown)
            assertEquals("$status", 1, world.writes.size)
        }
        // The server's own answers are failures.
        listOf(400, 409, 429, 500, 519, 528).forEach { status ->
            val world = open()
            world.answer { json("", status) }
            assertTrue("$status", world.account.write(Change.SetUnit(TemperatureUnit.F)) is WriteResult.Failed)
        }
    }

    @Test
    fun `without a connection nothing was sent`() = runTest {
        listOf(ConnectException("refused"), SSLHandshakeException("bad certificate"), IOException("wrapped", ConnectException("refused"))).forEach { error ->
            val world = open()
            world.answer { throw error }
            assertTrue("$error", world.account.write(Change.SetUnit(TemperatureUnit.F)) is WriteResult.Failed)
        }
    }

    @Test
    fun `a write goes on when its caller is gone, and the next waits for it`() = runTest {
        val world = open()
        var arrived = 0
        world.answer { delay(1_000); arrived++; json("", 204) }
        val caller = launch { world.account.write(Change.Remove(oslo)) }
        advanceTimeBy(500)
        caller.cancel()
        runCurrent()
        assertEquals(WriteResult.Ignored, world.account.write(Change.Remove(oslo)))
        advanceUntilIdle()
        assertEquals(1, arrived)
        assertTrue(world.account.write(Change.Remove(oslo)) is WriteResult.Success)
        assertEquals(2, world.writes.size)
    }

    // --- Cities and the unit ---

    @Test
    fun `adding a city`() = runTest {
        val rows = fixture["adds"].objects()
        rows.forEach { row ->
            val world = open()
            world.answer { reply(row["error"]) }
            val place = places.single { it.id == row.long("id") }
            assertEquals(row.message(), world.account.write(Change.Add(place)).text())
            val sent = row.getValue("sent").jsonObject
            assertEquals(sent.keys, parseJson(world.writes.single().text).jsonObject.keys)
            // 0 and 0.0 are the same number to the server.
            fun plain(o: JsonObject) = o.mapValues { (_, v) -> (v as JsonPrimitive).let { if (it.isString || it is JsonNull) it else it.doubleOrNull } }
            assertEquals(plain(sent), plain(parseJson(world.writes.single().text).jsonObject))
        }
        assertEquals(5, rows.size)

        val world = open()
        world.answer { reply(null) }
        assertEquals(WriteResult.Success("Added Paris."), world.account.write(Change.Add(paris)))
        world.assertSent(
            HttpMethod.Post, "rest/v1/rpc/follow_city", emptyMap(), "access-1",
            """{"p_id":2988507,"p_name":"Paris","p_admin1":"Île-de-France Region","p_country":"France","p_lat":48.85341,"p_lon":2.3488,"p_timezone":"Europe/Paris"}""",
        )
    }

    @Test
    fun `removing a city`() = runTest {
        val lisbon = City(2267057, "Lisbon")
        fixture["removes"].objects().forEach { row ->
            val world = open()
            world.answer { reply(row["error"]) }
            assertEquals(row.message(), world.account.write(Change.Remove(lisbon)).text())
            val filters = row.getValue("sent").jsonArray.associate { it.jsonArray[0].jsonPrimitive.content to "eq." + it.jsonArray[1].jsonPrimitive.content.replace("u1", USER) }
            world.assertSent(HttpMethod.Delete, "rest/v1/user_cities", filters, "access-1", null)
        }
    }

    @Test
    fun `saving the unit`() = runTest {
        fixture["units"].objects().forEach { row ->
            val world = open()
            world.answer { reply(row["error"]) }
            assertEquals(row.message(), world.account.write(Change.SetUnit(TemperatureUnit.F)).text())
            world.assertSent(
                HttpMethod.Post, "rest/v1/profiles", emptyMap(), "access-1",
                row.getValue("sent").toString().replace("u1", USER), prefer = "resolution=merge-duplicates",
            )
        }
    }

    @Test
    fun `a new city's latest rows`() = runTest {
        val world = open()
        world.answer {
            when (it.path.substringAfterLast('/')) {
                "latest_readings" -> json("""[{"city_id":3143244,"source":"open-meteo","slot":"day","local_date":"2026-12-29","temperature_c":4}]""")
                "latest_air_quality" -> json("""[{"city_id":3143244,"slot":"day","local_date":"2026-12-29","european_aqi":20}]""")
                "latest_sea_temperature" -> json("[]")
                "latest_pictures" -> json("""[{"city_id":3143244,"local_date":"2026-12-28","slot":"day","layer":"TrueColor","bbox":[58,8,61,13],"storage_path":"3143244/2026-12-28/day.jpg"}]""")
                "city-pictures" -> json("""[{"path":"3143244/2026-12-28/day.jpg","signedURL":"/object/sign/city-pictures/3143244/2026-12-28/day.jpg?token=t","error":null}]""")
                else -> json("{}", 500)
            }
        }
        val steps = world.account.latest(oslo).toList().map { (it as Loaded.Success).value }
        assertEquals(CityWithLatest(oslo, emptyList()), steps.first())
        assertEquals(4.0, steps.last().latest.single().temperatureC!!, 0.0)
        assertEquals(Latest(AirReading(Slot.DAY, LocalDate.of(2026, 12, 29), aqi = 20.0)), steps.last().weather.air)
        assertEquals(Latest(null), steps.last().weather.sea)
        assertNull("a failed read stays out", steps.last().weather.sunshine)
        assertTrue((steps.last().weather.picture as Part.Ready).value!!.address!!.endsWith("/3143244/2026-12-28/day.jpg?token=t"))
        assertEquals(setOf("latest_readings", "latest_air_quality", "latest_sea_temperature", "latest_sunshine", "latest_pictures", "city-pictures"), world.server.requests.map { it.path.substringAfterLast('/') }.toSet())
        world.server.requests.filterNot { it.path.startsWith("storage/") }.forEach { assertTrue(it.isRead); assertEquals("eq.3143244", it.url.parameters["city_id"]) }
    }

    // --- Unknown outcomes ---

    private val changes = listOf(Change.Add(paris), Change.Remove(oslo), Change.SetUnit(TemperatureUnit.F))

    @Test
    fun `no answer after sending is unknown, and is never sent again`() = runTest {
        val silences = listOf<suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData>(
            { awaitCancellation() }, { throw IOException("connection reset") }, { json("", 502) }, { json("{}", 503) }, { json("", 504) },
        )
        changes.forEach { change ->
            silences.forEach { silence ->
                val world = open()
                world.answer(silence)
                assertEquals(WriteResult.Unknown(CityText.CHECKING), world.account.write(change))
                advanceTimeBy(300_000)
                assertEquals(1, world.server.requests.size)
            }
        }
        val world = open()
        world.answer { awaitCancellation() }
        val start = currentTime
        world.account.write(changes[0])
        assertEquals(20_000, currentTime - start)
    }

    @Test
    fun `checking reads the list or the setting and sends nothing`() = runTest {
        suspend fun check(change: Change, body: String, status: Int = 200): WriteResult {
            val world = open()
            world.answer { json(body, status) }
            val result = world.account.check(change)
            val request = world.server.requests.single()
            assertTrue(request.isRead)
            assertEquals(if (change is Change.SetUnit) "rest/v1/profiles" else "rest/v1/user_cities", request.path)
            assertEquals("eq.$USER", request.url.parameters[if (change is Change.SetUnit) "id" else "user_id"])
            return result
        }
        val both = """[{"city_id":2988507},{"city_id":3143244}]"""
        val (add, remove, unit) = changes
        assertEquals(WriteResult.Success("Added Paris."), check(add, both))
        assertEquals(WriteResult.Failed(CityText.ADD_FAILED), check(add, "[]"))
        assertEquals(WriteResult.Failed(CityText.REMOVE_FAILED), check(remove, both))
        assertEquals(WriteResult.Success("Removed Oslo."), check(remove, "[]"))
        assertEquals(WriteResult.Success("Saved"), check(unit, """[{"unit":"F"}]"""))
        assertEquals(WriteResult.Failed(AccountText.NETWORK), check(unit, """[{"unit":"C"}]"""))
        assertEquals("no row means °C", WriteResult.Success("Saved"), check(Change.SetUnit(TemperatureUnit.C), "[]"))
        changes.forEach { assertEquals(WriteResult.Unknown(CityText.CHECK_FAILED), check(it, "{}", 500)) }
    }

    // --- One at a time ---

    @Test
    fun `a double call sends one request`() = runTest {
        val calls = changes.map { change -> suspend { w: World -> w.account.write(change) } } + listOf(
            { w: World -> w.backend.resendConfirmation(EMAIL) },
            { w: World -> w.backend.requestReset(EMAIL) },
            { w: World -> w.backend.changePassword("wrong", NEW, NEW) },
            { w: World -> (w.backend.signUp(EMAIL, OLD, OLD) as SignUpResult.Done).result },
        )
        calls.forEachIndexed { i, call ->
            val world = open()
            world.answer { delay(1_000); json("""{"msg":"No"}""", 400) }
            val results = List(2) { async { call(world) } }.awaitAll()
            assertEquals("call $i", 1, world.server.requests.size)
            assertEquals("call $i", WriteResult.Ignored, results[1])
            assertTrue("call $i", results[0] != WriteResult.Ignored)
            // It is free again afterwards.
            call(world)
            assertEquals("call $i", 2, world.server.requests.size)
        }
    }

    @Test
    fun `two cities can't be added at once, but two can be removed, and nothing is sent during a check`() = runTest {
        val world = open()
        world.answer { delay(1_000); if (it.isRead) json("[]") else reply(null) }
        val adds = places.take(2).map { async { world.account.write(Change.Add(it)) } }.awaitAll()
        assertEquals(listOf(WriteResult.Success("Added Paris."), WriteResult.Ignored), adds)
        val removes = listOf(1L, 2L).map { async { world.account.write(Change.Remove(City(it, "City $it"))) } }.awaitAll()
        assertEquals(listOf(WriteResult.Success("Removed City 1."), WriteResult.Success("Removed City 2.")), removes)
        world.server.requests.clear()
        val check = async { world.account.check(changes[0]) }
        runCurrent()
        assertEquals(WriteResult.Ignored, world.account.write(changes[0]))
        check.await()
        assertTrue(world.server.requests.single().isRead)
    }

    // --- Account forms ---

    @Test
    fun `sign-up`() = runTest {
        fixture["sign_up"].objects().forEach { row ->
            val world = World(this, null)
            world.answer { reply(row["error"], """{"id":"$USER","aud":"authenticated","email":"$EMAIL"}""") }
            assertEquals(row.message(), (world.backend.signUp(" $EMAIL ", OLD, OLD) as SignUpResult.Done).result.text())
            world.assertSent(
                HttpMethod.Post, "auth/v1/signup", mapOf("redirect_to" to "https://treefinderer.github.io/weather/"), SupabaseConfig.ANON_KEY,
                """{"email":"$EMAIL","password":"$OLD","data":{},"gotrue_meta_security":{}}""",
            )
            assertNull(world.store.text)
        }
        val world = World(this, null)
        world.answer { json(sessionJson()) }
        assertEquals(SignUpResult.SignedIn, world.backend.signUp(EMAIL, OLD, OLD))
        assertTrue("access-1" in world.store.text!!)
        assertEquals("person@example.com", world.backend.email())
    }

    @Test
    fun `resend and reset request`() = runTest {
        val redirect = mapOf("redirect_to" to "https://treefinderer.github.io/weather/")
        fixture["resend"].objects().forEach { row ->
            val world = World(this, null)
            world.answer { reply(row["error"], "{}") }
            assertEquals(row.message(), world.backend.resendConfirmation("$EMAIL ").text())
            world.assertSent(HttpMethod.Post, "auth/v1/resend", redirect, SupabaseConfig.ANON_KEY, """{"email":"$EMAIL","type":"signup","gotrue_meta_security":{}}""")
        }
        fixture["reset"].objects().forEach { row ->
            val world = World(this, null)
            world.answer { reply(row["error"], "{}") }
            assertEquals(row.message(), world.backend.requestReset(EMAIL).text())
            world.assertSent(HttpMethod.Post, "auth/v1/recover", redirect, SupabaseConfig.ANON_KEY, """{"email":"$EMAIL","gotrue_meta_security":{}}""")
        }
    }

    private val HttpRequestData.isCheck get() = url.parameters["grant_type"] == "password"

    @Test
    fun `changing the password`() = runTest {
        fixture["change_password"].objects().forEach { row ->
            val world = open()
            val before = world.store.text
            world.answer { if (it.isCheck) reply(row["check"], sessionJson("access-2", "refresh-2")) else reply(row["error"], """{"id":"$USER"}""") }
            assertEquals(row.message(), world.backend.changePassword(OLD, NEW, NEW).text())
            val sent = world.server.requests
            assertEquals(row.long("requests")!!.toInt(), sent.size)
            assertEquals("auth/v1/token" to "Bearer ${SupabaseConfig.ANON_KEY}", sent[0].path to sent[0].headers[HttpHeaders.Authorization])
            assertEquals(parseJson("""{"email":"person@example.com","password":"$OLD","gotrue_meta_security":{}}"""), parseJson(sent[0].text))
            if (sent.size == 1) {
                assertEquals("the session stays as it was", before, world.store.text)
            } else {
                assertEquals(HttpMethod.Put to "auth/v1/user", sent[1].method to sent[1].path)
                assertEquals("Bearer access-2", sent[1].headers[HttpHeaders.Authorization])
                assertEquals(parseJson("""{"password":"$NEW"}"""), parseJson(sent[1].text))
                assertTrue("one session, the new one", "refresh-2" in world.store.text!! && "refresh-1" !in world.store.text!!)
            }
            // Still signed in either way.
            world.answer { json("[]") }
            assertTrue(world.account.cities().last() is Loaded.Success)
        }
    }

    @Test
    fun `the session from a password change refreshes`() = runTest {
        val world = open()
        world.answer { if (it.isCheck) json(sessionJson("access-2", "refresh-2", expiresIn = 30)) else json("""{"id":"$USER"}""") }
        assertEquals(WriteResult.Success("Password changed."), world.backend.changePassword(OLD, NEW, NEW))
        world.answer { if (it.isRefresh) json(sessionJson("access-3", "refresh-3")) else json("[]") }
        assertTrue(world.account.cities().last() is Loaded.Success)
        assertEquals("""{"refresh_token":"refresh-2"}""", world.server.requests.single { it.isRefresh }.text)
        assertTrue("refresh-3" in world.store.text!!)
    }

    @Test
    fun `account requests without an answer`() = runTest {
        val world = open()
        world.answer { awaitCancellation() }
        assertEquals(SignUpResult.Done(WriteResult.Unknown("${AccountText.NETWORK} ${AccountText.ACCOUNT_MAY_EXIST}")), world.backend.signUp(EMAIL, OLD, OLD))
        assertEquals(WriteResult.Unknown(AccountText.NETWORK), world.backend.resendConfirmation(EMAIL))
        assertEquals(WriteResult.Unknown(AccountText.NETWORK), world.backend.requestReset(EMAIL))
        assertEquals("nothing has changed yet", WriteResult.Failed(AccountText.NETWORK), world.backend.changePassword(OLD, NEW, NEW))
        assertEquals(4, world.server.requests.size)
        world.answer { if (it.isCheck) json(sessionJson("access-2", "refresh-2")) else throw IOException("reset") }
        assertEquals(WriteResult.Unknown("${AccountText.NETWORK} ${AccountText.PASSWORD_MAY_HAVE_CHANGED}"), world.backend.changePassword(OLD, NEW, NEW))
        assertEquals(6, world.server.requests.size)
        assertTrue("the session that works either way", "refresh-2" in world.store.text!!)
    }

    @Test
    fun `what can't be used is never sent`() = runTest {
        val world = open()
        listOf("", " ", "ann", "a b@c.d", "@c.d").forEach {
            assertEquals(WriteResult.Failed(AccountText.EMAIL_NEEDED), world.backend.requestReset(it))
            assertEquals(WriteResult.Failed(AccountText.EMAIL_NEEDED), world.backend.resendConfirmation(it))
            assertEquals(SignUpResult.Done(WriteResult.Failed(AccountText.EMAIL_NEEDED)), world.backend.signUp(it, OLD, OLD))
        }
        assertEquals(SignUpResult.Done(WriteResult.Failed(AccountText.PASSWORD_RULE)), world.backend.signUp(EMAIL, "short", "short"))
        assertEquals(WriteResult.Failed(AccountText.MISMATCH), world.backend.changePassword(OLD, NEW, OLD))
        assertEquals(WriteResult.Failed(AccountText.CURRENT_NEEDED), world.backend.changePassword("", NEW, NEW))
        assertEquals(emptyList<String>(), world.server.paths())
    }

    // --- Session ---

    @Test
    fun `an ended session ends the write, which isn't sent again`() = runTest {
        changes.forEach { change ->
            val world = open()
            world.answer { if (it.isRefresh) json("""{"error_code":"refresh_token_not_found","msg":"No"}""", 400) else json("""{"code":"PGRST301"}""", 401) }
            assertEquals(WriteResult.SessionEnded, world.account.write(change))
            assertEquals(1, world.writes.size)
            assertNull(world.store.text)
        }
        // Ended before it was sent.
        val world = World(this, storedSession(Instant.now().minusSeconds(60))).also { it.backend.restoreSession() }
        world.answer { json("""{"msg":"No"}""", 400) }
        assertEquals(WriteResult.SessionEnded, world.account.write(changes[0]))
        assertEquals(0, world.writes.size)
        assertEquals(WriteResult.SessionEnded, world.backend.changePassword(OLD, NEW, NEW))
    }

    @Test
    fun `a password change whose session was ended elsewhere`() = runTest {
        val world = open()
        world.answer {
            when {
                it.isCheck -> json(sessionJson("access-2", "refresh-2"))
                it.isRefresh -> json("""{"msg":"No"}""", 400)
                else -> json("""{"code":"session_not_found","message":"Session not found"}""", 403)
            }
        }
        assertEquals(WriteResult.SessionEnded, world.backend.changePassword(OLD, NEW, NEW))
        assertNull(world.store.text)
    }

    @Test
    fun `a refused token is refreshed for the next try, but the write isn't replayed`() = runTest {
        val world = open()
        world.answer {
            when {
                it.isRefresh -> json(sessionJson("access-2", "refresh-2"))
                it.headers[HttpHeaders.Authorization] == "Bearer access-2" -> reply(null)
                else -> json("""{"code":"PGRST301","message":"JWT expired"}""", 401)
            }
        }
        assertEquals(WriteResult.Failed(CityText.ADD_FAILED), world.account.write(changes[0]))
        assertEquals(1, world.writes.size)
        assertEquals(WriteResult.Success("Added Paris."), world.account.write(changes[0]))
        assertEquals(2, world.writes.size)
    }

    @Test
    fun `an expired session is refreshed before the write`() = runTest {
        val world = World(this, storedSession(Instant.now().minusSeconds(60))).also { it.backend.restoreSession() }
        world.answer { if (it.isRefresh) json(sessionJson("access-2", "refresh-2")) else reply(null) }
        assertEquals(WriteResult.Success("Added Paris."), world.account.write(changes[0]))
        assertEquals("Bearer access-2", world.writes.single().headers[HttpHeaders.Authorization])
        world.server.requests.clear()

        val offline = World(this, storedSession(Instant.now().minusSeconds(60))).also { it.backend.restoreSession() }
        offline.answer { throw IOException("offline") }
        assertEquals("known not to be sent", WriteResult.Failed(CityText.ADD_FAILED), offline.account.write(changes[0]))
        assertEquals(0, offline.writes.size)
    }

    @Test
    fun `sign-out during a write`() = runTest {
        listOf(204, 401, 500).forEach { status ->
            val world = open()
            world.answer { if (it.path == "auth/v1/logout" || it.isRefresh) json("", 204) else { delay(5_000); json("{}", status) } }
            val write = async { world.account.write(changes[0]) }
            runCurrent()
            world.backend.signOut()
            assertNull(world.store.text)
            assertEquals(WriteResult.Ignored, write.await())
            advanceUntilIdle()
            assertNull(world.store.text)
            assertNull(world.backend.email())
            assertEquals("no refresh for a session that is gone", 0, world.server.requests.count { it.isRefresh })
        }
    }

    @Test
    fun `sign-out while the current password is checked`() = runTest {
        val world = open()
        world.answer { if (it.isCheck) { delay(5_000); json(sessionJson("access-2", "refresh-2")) } else json("", 204) }
        val change = async { world.backend.changePassword(OLD, NEW, NEW) }
        runCurrent()
        val signingOut = async { world.backend.signOut() }
        runCurrent()
        assertNull("off the disk at once", world.store.text)
        signingOut.await()
        assertEquals(WriteResult.Ignored, change.await())
        assertEquals("the password was never sent", listOf("auth/v1/token", "auth/v1/logout"), world.server.requests.map { it.path })
        assertNull(world.store.text)
        assertFalse(world.backend.restoreSession())
    }

    @Test
    fun `sign-out while the new password is on its way`() = runTest {
        val world = open()
        world.answer {
            when {
                it.isCheck -> json(sessionJson("access-2", "refresh-2"))
                it.method == HttpMethod.Put -> { delay(5_000); json("""{"id":"$USER"}""") }
                else -> json("", 204)
            }
        }
        val change = async { world.backend.changePassword(OLD, NEW, NEW) }
        advanceTimeBy(1_000)
        assertTrue("refresh-2" in world.store.text!!)
        world.backend.signOut()
        assertEquals("Bearer access-2", world.server.requests.last().headers[HttpHeaders.Authorization])
        assertNull(world.store.text)
        assertEquals(WriteResult.Ignored, change.await())
        advanceUntilIdle()
        assertNull(world.store.text)
    }

    @Test
    fun `another sign-in during a late reply`() = runTest {
        listOf(204, 401).forEach { status ->
            val world = open()
            world.answer {
                when {
                    it.isCheck -> json(sessionJson("other-1", "other-refresh-1"))
                    it.path == "auth/v1/logout" -> json("", 204)
                    it.headers[HttpHeaders.Authorization] == "Bearer access-1" -> { delay(5_000); json("{}", status) }
                    else -> json("{}", 201)
                }
            }
            val late = async { world.account.write(changes[0]) }
            runCurrent()
            world.backend.signOut()
            assertEquals(SignInResult.Success, world.backend.signIn("other@example.com", OLD))
            // The new account isn't held up by the old one's write.
            assertEquals(WriteResult.Success("Added Paris."), world.account.write(changes[0]))
            assertEquals("Bearer other-1", world.writes.last().headers[HttpHeaders.Authorization])
            assertEquals(WriteResult.Ignored, late.await())
            assertTrue("other-refresh-1" in world.store.text!!)
            assertEquals(0, world.server.requests.count { it.isRefresh })
        }
    }

    @Test
    fun `a write that waited for a refresh is never sent as the next account`() = runTest {
        val world = World(this, storedSession(Instant.now().minusSeconds(60))).also { it.backend.restoreSession() }
        world.answer {
            when {
                it.isRefresh -> { delay(5_000); json(sessionJson("access-2", "refresh-2")) }
                it.isCheck -> json(sessionJson("other-1", "other-refresh-1"))
                else -> json("", 204)
            }
        }
        val writes = changes.map { async { world.account.write(it) } }
        runCurrent()
        val signingOut = async { world.backend.signOut() }
        runCurrent()
        assertEquals(SignInResult.Success, world.backend.signIn("other@example.com", OLD))
        signingOut.await()
        assertEquals(List(3) { WriteResult.Ignored }, writes.awaitAll())
        assertEquals("only the sign-in", listOf("auth/v1/token"), world.writes.map { it.path })
        assertTrue("other-refresh-1" in world.store.text!!)
    }

    @Test
    fun `a token refresh during a write`() = runTest {
        val world = open()
        world.answer {
            when {
                it.isRefresh -> json(sessionJson("access-2", "refresh-2"))
                it.isRead -> if (it.headers[HttpHeaders.Authorization] == "Bearer access-2") json("[]") else json("{}", 401)
                else -> { delay(5_000); reply(null) }
            }
        }
        val write = async { world.account.write(changes[0]) }
        runCurrent()
        assertTrue(world.account.cities().last() is Loaded.Success)
        val refreshed = world.store.text
        assertTrue("refresh-2" in refreshed!!)
        assertEquals(WriteResult.Success("Added Paris."), write.await())
        assertEquals("the write leaves the new session alone", refreshed, world.store.text)
        assertEquals(1, world.writes.size)
    }

    // --- Safety ---

    @Test
    fun `no PKCE challenge in any request`() = runTest {
        val world = open()
        world.answer { if (it.isCheck) json(sessionJson("access-2", "refresh-2")) else json("{}") }
        world.backend.signUp(EMAIL, OLD, OLD)
        world.backend.resendConfirmation(EMAIL)
        world.backend.requestReset(EMAIL)
        world.backend.changePassword(OLD, NEW, NEW)
        world.backend.signIn(EMAIL, OLD)
        assertEquals(6, world.server.requests.size)
        world.server.requests.forEach { assertFalse("${it.url}", "code_challenge" in it.text || "code_challenge" in it.url.toString()) }
    }

    @Test
    fun `passwords stay out of logs, storage and results`() = runTest {
        val seen = ByteArrayOutputStream()
        val print = PrintStream(seen, true)
        val (out, err) = System.out to System.err
        val root = Logger.getLogger("")
        val level = root.level
        val handler = object : Handler() {
            override fun publish(record: LogRecord) = print.println("${record.message} ${record.parameters?.toList()} ${record.thrown?.stackTraceToString()}")
            override fun flush() = Unit
            override fun close() = Unit
        }
        val results = mutableListOf<Any>()
        val stored = mutableListOf<String?>()
        System.setOut(print)
        System.setErr(print)
        root.level = Level.ALL
        root.addHandler(handler)
        try {
            listOf<suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData>(
                { json(sessionJson("access-2", "refresh-2")) }, { json("not json", 400) }, { throw IOException("reset") }, { awaitCancellation() },
                { if (it.isCheck) json(sessionJson("access-2", "refresh-2")) else throw IllegalStateException("odd") },
            ).forEach { reply ->
                val world = open()
                world.answer(reply)
                results += world.backend.signUp(EMAIL, OLD, OLD)
                results += world.backend.changePassword(OLD, NEW, NEW)
                results += world.backend.signIn(EMAIL, OLD)
                results.addAll(world.server.requests.map { "$it ${it.body} ${it.url} ${it.headers}" })
                stored += world.store.text
            }
        } finally {
            root.removeHandler(handler)
            root.level = level
            System.setOut(out)
            System.setErr(err)
        }
        // supabase-kt's own sign-in sends text content, whose toString Ktor shortens to its first characters.
        listOf(seen.toString(), stored.toString(), results.toString()).forEach { text -> listOf(OLD, NEW).forEach { assertFalse(text, it in text) } }
    }

    @Test
    fun `the demo has no way to write`() = runTest {
        val world = open()
        assertFalse((world.backend.demo as Any) is AccountRepository)
        val names = DemoRepository::class.java.declaredMethods.filterNot { it.isSynthetic }.map { it.name.lowercase() }
        listOf("write", "check", "post", "put", "delete", "send").forEach { word -> assertTrue(word, names.none { it.startsWith(word) }) }
        world.backend.demo.cities().last()
        assertEquals(listOf(HttpMethod.Get to "functions/v1/demo"), world.server.requests.map { it.method to it.path })
    }
}

private val HttpRequestData.path get() = url.encodedPath.trimStart('/')

private val HttpRequestData.text: String
    get() = when (val content = body) {
        is OutgoingContent.ByteArrayContent -> content.bytes().decodeToString()
        else -> ""
    }
