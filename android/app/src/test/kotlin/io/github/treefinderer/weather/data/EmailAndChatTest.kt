package io.github.treefinderer.weather.data

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import io.github.treefinderer.weather.FakePictures
import io.github.treefinderer.weather.calc.CityText
import io.github.treefinderer.weather.calc.EmailForm
import io.github.treefinderer.weather.calc.EmailText
import io.github.treefinderer.weather.calc.ChatText
import io.github.treefinderer.weather.calc.oneLine
import io.github.treefinderer.weather.calc.toSettings
import io.github.treefinderer.weather.model.AlertRange
import io.github.treefinderer.weather.model.AlertRule
import io.github.treefinderer.weather.model.ChatTurn
import io.github.treefinderer.weather.model.EmailAccount
import io.github.treefinderer.weather.model.EmailSettings
import io.github.treefinderer.weather.model.FollowedCity
import io.github.treefinderer.weather.ui.Chat
import io.github.treefinderer.weather.ui.ChatUi
import io.github.treefinderer.weather.ui.Speaker
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.OutgoingContent
import java.io.File
import java.io.IOException
import java.net.UnknownHostException
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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

/**
 * Email settings, range alerts and chat against mocked HTTP only (spec 0029, phase 6). Expected messages and payloads come
 * from the shared fixture, which was taken from the website.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EmailAndChatTest {
    private val fixture = parseJson(File(System.getProperty("parityFixture")!!).readText()).jsonObject.getValue("phase6").jsonObject
    private val cities = fixture["cities"].cities()
    private val settings = EmailSettings(true, "Europe/Oslo", 7, daily = true, weekly = false, 1, null)
    private val range = AlertRange(3143244, "temperature", "outside", "both", -10.0, 25.5)
    private val row = """{"id":7,"city_id":3143244,"metric":"temperature","condition":"outside","slot":"both","min_value":-10,"max_value":25.5,"created_at":"2026-12-01T00:00:00Z"}"""

    private fun kotlinx.serialization.json.JsonElement?.cities() = objects().map { FollowedCity(it.long("id")!!, it.text("name")!!) }

    private class World(val scope: TestScope, stored: String? = storedSession(Instant.now().plusSeconds(3000))) {
        private val dispatcher = StandardTestDispatcher(scope.testScheduler)
        val server = MockServer(dispatcher)
        val store = MemoryStore(stored)
        val backend = SupabaseBackend(server.engine, store.sessions, Instant::now, dispatcher, server.engine, FakePictures())
        val account get() = backend.account
        val sent get() = server.requests
        fun answer(reply: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) { server.respondTo = reply }
    }

    private suspend fun TestScope.open() = World(this).also { it.backend.restoreSession() }

    private fun MockRequestHandleScope.reply(error: Any?, success: String = ""): HttpResponseData = when {
        error == null || error is JsonNull -> json(success, if (success.isEmpty()) 204 else 200)
        error is JsonObject -> json(error.toString(), error.long("status")!!.toInt())
        else -> throw UnknownHostException("offline")
    }

    private fun WriteResult.text() = when (this) {
        is WriteResult.Success -> message
        is WriteResult.Failed -> message
        else -> "$this"
    }

    private fun HttpRequestData.query() = url.parameters.entries().associate { it.key to it.value.single() }

    /** 0 and 0.0 are the same number to the server. */
    private fun plain(body: JsonObject) = body.mapValues { (_, v) -> if (v is JsonPrimitive && !v.isString) v.doubleOrNull ?: v else v }

    private fun assertBody(expected: JsonObject, request: HttpRequestData) {
        val mine = parseJson(expected.toString().replace("\"u1\"", "\"$USER\"")).jsonObject
        assertEquals(plain(mine), plain(parseJson(request.text).jsonObject))
    }

    // --- Settings ---

    @Test
    fun `saving the settings`() = runTest {
        val rows = fixture["saves"].objects()
        rows.forEach { row ->
            val followed = row["cities"]?.cities() ?: cities
            val stored = (row["stored"] as? JsonObject)?.toEmailSettings()
            val set = row.getValue("set").jsonObject
            val filled = set.toEmailSettings()
            val form = EmailForm(
                filled.enabled, filled.timezone, filled.sendHour, filled.daily, filled.weekly, filled.weeklyDay,
                set.getValue("ticked").jsonArray.map { it.jsonPrimitive.content.toLong() }.toSet(),
            )
            val made = form.toSettings(stored, followed)
            if (row["sent"] is JsonNull) {
                assertNull("$row", made)
                assertEquals(EmailText.CHOOSE_CITY, row.text("cities_message"))
                return@forEach
            }
            val world = open()
            world.answer { reply(row["error"]) }
            assertEquals("$row", row.text("message"), world.account.write(Change.SaveEmail(made!!)).text())
            val request = world.sent.single()
            assertEquals(HttpMethod.Post to "rest/v1/notification_settings", request.method to request.path)
            assertEquals(mapOf("on_conflict" to "user_id"), request.query())
            assertEquals("Bearer access-1", request.headers[HttpHeaders.Authorization])
            // Nothing is asked back, so the link for unsubscribing never comes either.
            assertEquals("resolution=merge-duplicates", request.headers["Prefer"])
            assertBody(row.getValue("sent").jsonArray[0].jsonObject, request)
        }
        assertEquals(11, rows.size)
    }

    @Test
    fun `a lost save is compared with the server's values, and never sent again`() = runTest {
        fun row(hour: Int) = """[{"enabled":true,"timezone":"Europe/Oslo","send_hour":$hour,"daily":true,"weekly":false,"weekly_day":1,"digest_city_ids":null}]"""
        val change = Change.SaveEmail(settings)
        listOf(row(7) to WriteResult.Success(EmailText.SAVED), row(8) to WriteResult.Failed(EmailText.SAVE_FAILED), "[]" to WriteResult.Failed(EmailText.SAVE_FAILED)).forEach { (stored, expected) ->
            val world = open()
            world.answer { if (it.isRead) json(stored) else awaitCancellation() }
            assertTrue(world.account.write(change) is WriteResult.Unknown)
            assertEquals(20_000, currentTime % 20_001)
            advanceTimeBy(1)
            assertEquals(expected, world.account.check(change))
            assertEquals(1, world.sent.count { !it.isRead })
        }
        val world = open()
        world.answer { throw IOException("offline") }
        assertEquals(WriteResult.Unknown(CityText.CHECK_FAILED), world.account.check(change))
    }

    // --- Reading ---

    private fun World.answerEmail(allowed: String = "true", allowedStatus: Int = 200, alerts: String = "[$row]") = answer {
        when (it.path) {
            "rest/v1/rpc/notify_allowed" -> json(allowed, allowedStatus)
            "rest/v1/notification_settings" -> json("""[{"enabled":true,"timezone":"Europe/Oslo","send_hour":7,"daily":true,"weekly":false,"weekly_day":1,"digest_city_ids":[3143244]}]""")
            "rest/v1/alert_rules" -> json(alerts)
            "rest/v1/user_cities" -> json("""[{"city_id":3143244,"added_at":"2026-12-01","cities":{"id":3143244,"name":"Oslo"}},{"city_id":5,"added_at":"2026-12-02","cities":null}]""")
            else -> json("{}", 404)
        }
    }

    @Test
    fun `everything the screen needs is read, and never the unsubscribe id`() = runTest {
        val world = open()
        world.answerEmail()
        val account = (world.account.emailAccount() as Loaded.Success).value
        assertTrue(account.allowed)
        assertEquals(settings.copy(cityIds = listOf(3143244)), account.settings)
        assertEquals(listOf(AlertRule(7, range)), account.alerts)
        assertEquals(listOf(FollowedCity(3143244, "Oslo")), account.cities)
        assertEquals(4, world.sent.size)
        world.sent.filter { it.isRead }.forEach { assertEquals("eq.$USER", it.url.parameters["user_id"]) }
        assertEquals("enabled,timezone,send_hour,daily,weekly,weekly_day,digest_city_ids", world.sent.single { it.path.endsWith("notification_settings") }.url.parameters["select"]!!.replace(" ", ""))
        world.sent.forEach { assertFalse("unsub" in "${it.url} ${it.text}" || "*" in "${it.url}") }
    }

    @Test
    fun `anything but true means not allowed, and a failed request fails it all`() = runTest {
        listOf("false", "null", "\"true\"", "1", "[]", "{}").forEach { reply ->
            val world = open()
            world.answerEmail(reply)
            assertFalse(reply, (world.account.emailAccount() as Loaded.Success).value.allowed)
        }
        val broken = open()
        broken.answerEmail("{}", 500)
        assertEquals(Loaded.Failed, broken.account.emailAccount())
        val alerts = open()
        alerts.answerEmail(alerts = "not json")
        assertEquals(Loaded.Failed, alerts.account.emailAccount())
        val ended = open()
        ended.answer { if (it.isRefresh) json("""{"msg":"No"}""", 400) else json("{}", 401) }
        assertEquals(Loaded.SessionEnded, ended.account.emailAccount())
    }

    // --- Alerts ---

    @Test
    fun `adding an alert`() = runTest {
        val rows = fixture["adds"].objects().filter { it["sent"] is JsonObject }
        rows.forEach { row ->
            val body = row.getValue("sent").jsonObject
            val alert = JsonObject(body + ("id" to JsonPrimitive(9)))
            val world = open()
            world.answer { reply(row["error"], alert.toString()) }
            val result = world.account.write(Change.AddAlert(alert.toAlert()!!.range, emptySet()))
            assertEquals("$row", row.text("message"), result.text())
            if (result is WriteResult.Success) assertEquals(alert.toAlert(), result.alert)
            val request = world.sent.single()
            assertEquals(HttpMethod.Post to "rest/v1/alert_rules", request.method to request.path)
            assertEquals("return=representation" to "application/vnd.pgrst.object+json", request.headers["Prefer"] to request.headers[HttpHeaders.Accept])
            assertEquals(setOf("select"), request.query().keys)
            assertBody(body, request)
        }
        assertTrue(rows.size > 10)
        assertTrue(EmailText.LIMIT in rows.map { it.text("message") })
    }

    @Test
    fun `an added alert whose reply can't be read is found in the list`() = runTest {
        val world = open()
        world.answer { if (it.isRead) json("[$row]") else json("", 201) }
        assertEquals(WriteResult.Success(EmailText.ADDED, AlertRule(7, range)), world.account.write(Change.AddAlert(range, setOf(1))))
        assertEquals(1, world.sent.count { !it.isRead })
    }

    @Test
    fun `a lost add is looked up, and an older alert like it doesn't count`() = runTest {
        val lost = open()
        lost.answer { if (it.isRead) json("[$row]") else throw IOException("reset") }
        val change = Change.AddAlert(range, emptySet())
        assertTrue(lost.account.write(change) is WriteResult.Unknown)
        assertEquals(WriteResult.Success(EmailText.ADDED, AlertRule(7, range)), lost.account.check(change))
        assertEquals(WriteResult.Failed(EmailText.ADD_FAILED), lost.account.check(change.copy(known = setOf(7))))
        assertEquals(WriteResult.Failed(EmailText.ADD_FAILED), lost.account.check(change.copy(alert = range.copy(max = 26.0))))
        assertEquals(1, lost.sent.count { !it.isRead })
        lost.answer { throw IOException("offline") }
        assertEquals(WriteResult.Unknown(CityText.CHECK_FAILED), lost.account.check(change))
    }

    @Test
    fun `a stored alert with fewer digits is still the one that was sent`() = runTest {
        val sent = range.copy(min = -12.222222222222221, max = 1.0 / 3)
        val rounded = """{"id":7,"city_id":3143244,"metric":"temperature","condition":"outside","slot":"both","min_value":-12.2222222222222,"max_value":0.333333333333333}"""
        val change = Change.AddAlert(sent, setOf(1))
        val world = open()
        world.answer { if (it.isRead) json("[$rounded]") else throw IOException("reset") }
        assertTrue(world.account.write(change) is WriteResult.Unknown)
        assertEquals(7L, (world.account.check(change) as WriteResult.Success).alert?.id)
        assertEquals(WriteResult.Failed(EmailText.ADD_FAILED), world.account.check(change.copy(alert = sent.copy(min = -12.2222))))
        assertEquals(WriteResult.Failed(EmailText.ADD_FAILED), world.account.check(change.copy(alert = sent.copy(slot = "day"))))
        world.answer { if (it.isRead) json("[$rounded]") else json("", 201) }
        assertEquals("an unreadable reply", 7L, (world.account.write(change) as WriteResult.Success).alert?.id)
        assertTrue(change.isIn(EmailAccount(true, null, listOf(AlertRule(7, sent.copy(min = -12.2222222222222))), cities)))
    }

    @Test
    fun `deleting an alert`() = runTest {
        val rows = fixture["deletes"].objects()
        rows.forEach { row ->
            val world = open()
            world.answer { reply(row["error"]) }
            assertEquals("$row", row.getValue("message").jsonPrimitive.content, world.account.write(Change.DeleteAlert(row.long("id")!!)).text())
            val request = world.sent.single()
            assertEquals(HttpMethod.Delete to "rest/v1/alert_rules", request.method to request.path)
            assertEquals(mapOf("id" to "eq.${row.long("id")}", "user_id" to "eq.$USER"), request.query())
        }
        assertEquals(4, rows.size)
        val world = open()
        world.answer { if (it.isRead) json("[$row]") else throw IOException("reset") }
        assertTrue(world.account.write(Change.DeleteAlert(7)) is WriteResult.Unknown)
        assertEquals(WriteResult.Failed(EmailText.DELETE_FAILED), world.account.check(Change.DeleteAlert(7)))
        assertEquals(WriteResult.Success(""), world.account.check(Change.DeleteAlert(8)))
    }

    @Test
    fun `two taps send one, and a late reply after sign-out is dropped`() = runTest {
        listOf(Change.SaveEmail(settings), Change.AddAlert(range, emptySet()), Change.DeleteAlert(7)).forEach { change ->
            val world = open()
            world.answer { if (it.path == "auth/v1/logout") json("", 204) else { delay(5_000); json(row, 201) } }
            val first = async { world.account.write(change) }
            runCurrent()
            assertEquals(WriteResult.Ignored, world.account.write(change))
            world.backend.signOut()
            assertEquals(WriteResult.Ignored, first.await())
            assertEquals(1, world.sent.count { it.path != "auth/v1/logout" })
        }
    }

    // --- Chat ---

    private fun Chat.log() = ui.value.messages.map { (if (it.by == Speaker.USER) "You: " else "Assistant: ") + it.text }
    private fun ChatUi.count() = if (leftUnknown) "" else left?.let(ChatText::left) ?: "…"
    private fun JsonObject.log() = getValue("log").jsonArray.map { it.jsonArray[1].jsonPrimitive.content }

    private fun World.chat(signedIn: Boolean): Pair<Chat, Job> {
        val job = Job()
        return Chat(CoroutineScope(scope.coroutineContext + job), backend.assistant, { Instant.ofEpochMilli(scope.currentTime) }, {}).also { it.reset(signedIn) } to job
    }

    /** The fixture's {status, body}, or no connection. */
    private fun MockRequestHandleScope.chatReply(reply: Any?): HttpResponseData {
        val row = reply as? JsonObject ?: throw UnknownHostException("offline")
        return json(row.getValue("body").toString(), row.long("status")!!.toInt())
    }

    @Test
    fun `the chat as it opens`() = runTest {
        val rows = fixture.getValue("chat").jsonObject["opens"].objects()
        rows.forEach { row ->
            val signedIn = row.text("signed_in") == "true"
            val world = if (signedIn) open() else World(this, null)
            world.answer { chatReply(row["reply"]) }
            val (chat, job) = world.chat(signedIn)
            chat.shown()
            runCurrent()
            val request = world.sent.single()
            assertEquals(HttpMethod.Post to "functions/v1/chat", request.method to request.path)
            assertEquals(row["sent"], parseJson(request.text))
            assertEquals(SupabaseConfig.ANON_KEY, request.headers["apikey"])
            assertEquals("Bearer ${if (signedIn) "access-1" else SupabaseConfig.ANON_KEY}", request.headers[HttpHeaders.Authorization])
            assertEquals("$row", row.log(), chat.log())
            assertEquals("$row", row.getValue("count").jsonPrimitive.content, chat.ui.value.count())
            assertEquals("$row", row.text("can_ask"), "${!chat.ui.value.locked}")
            job.cancel()
        }
        assertEquals(9, rows.size)
    }

    @Test
    fun `chat questions and answers`() = runTest {
        val rows = fixture.getValue("chat").jsonObject["talks"].objects()
        rows.forEach { row ->
            val world = open()
            world.answer { json("""{"remaining":5,"resets_at":null}""") }
            val (chat, job) = world.chat(signedIn = true)
            chat.shown()
            runCurrent()
            world.sent.clear()
            row["asks"].objects().forEach { ask ->
                world.answer { chatReply(ask["reply"]) }
                chat.type(TextFieldValue(ask.text("text")!!))
                repeat(2) { chat.send() }
                runCurrent()
            }
            val sent = world.sent.map { request ->
                parseJson(request.text).jsonObject["messages"].objects().map { listOf(it.text("role"), it.text("content")) }
            }
            assertEquals("$row", row.getValue("sent").jsonArray.map { turns -> turns.jsonArray.map { turn -> turn.jsonArray.map { it.jsonPrimitive.content } } }, sent)
            assertEquals("$row", row.log(), chat.log())
            assertEquals("$row", row.getValue("count").jsonPrimitive.content, chat.ui.value.count())
            assertEquals("$row", row.text("can_ask"), "${!chat.ui.value.locked}")
            job.cancel()
        }
        assertEquals(11, rows.size)
    }

    @Test
    fun `an answer may take 30 seconds, and a lost one is never asked for again`() = runTest {
        val world = open()
        world.answer { delay(29_000); json("""{"reply":"Late","remaining":4}""") }
        val ask = listOf(ChatTurn(true, "Hello"))
        assertEquals("Late", (world.backend.assistant.ask(ask, true) as ChatReply.Answer).text)
        world.answer { awaitCancellation() }
        val before = currentTime
        assertEquals(ChatReply.Unavailable, world.backend.assistant.ask(ask, true))
        assertEquals(30_000, currentTime - before)
        listOf(401, 408, 500, 502, 504, 522).forEach { status ->
            world.answer { json("{}", status) }
            assertEquals(ChatReply.Unavailable, world.backend.assistant.ask(ask, true))
        }
        assertEquals("one request each", 8, world.sent.size)
    }

    @Test
    fun `a signed-in question is never a visitor's`() = runTest {
        val ended = World(this, storedSession(Instant.now().minusSeconds(60))).also { it.backend.restoreSession() }
        ended.answer { throw IOException("offline") }
        val ask = listOf(ChatTurn(true, "Hello"))
        assertEquals(ChatReply.Unavailable, ended.backend.assistant.ask(ask, true))
        ended.answer { json("""{"msg":"No"}""", 400) }
        assertEquals(ChatReply.SessionEnded, ended.backend.assistant.ask(ask, true))
        assertTrue(ended.sent.all { it.isRefresh })
    }

    @Test
    fun `the last 10 turns go along, and a used up day opens again`() = runTest {
        val world = open()
        val (chat, job) = world.chat(signedIn = true)
        world.answer { json("""{"reply":"ok","remaining":5}""") }
        repeat(12) { chat.type(TextFieldValue("Q$it")); chat.send(); runCurrent() }
        assertEquals(10, parseJson(world.sent.last().text).jsonObject["messages"].objects().size)
        val reset = Instant.ofEpochMilli(currentTime).plusSeconds(3600)
        world.answer { json("""{"error":"limit","remaining":0,"resets_at":"$reset"}""", 429) }
        chat.type(TextFieldValue("More"))
        chat.send()
        runCurrent()
        assertTrue(chat.ui.value.locked)
        world.sent.clear()
        chat.send()
        world.answer { json("""{"remaining":5,"resets_at":null}""") }
        advanceTimeBy(3_600_000)
        assertTrue(chat.ui.value.locked && world.sent.isEmpty())
        advanceTimeBy(1_001)
        runCurrent()
        assertFalse(chat.ui.value.locked)
        assertEquals(5, chat.ui.value.left)
        assertEquals("""{"messages":[]}""", world.sent.single().text)
        job.cancel()
    }

    @Test
    fun `a late reply from another session is dropped`() = runTest {
        val world = open()
        val (chat, job) = world.chat(signedIn = true)
        world.answer { delay(5_000); json("""{"reply":"Secret","remaining":1}""") }
        chat.type(TextFieldValue("Mine"))
        chat.send()
        runCurrent()
        chat.type(TextFieldValue("draft"))
        chat.reset(signedIn = false)
        advanceUntilIdle()
        assertEquals(listOf("Assistant: ${ChatText.GREETING_SIGNED_OUT}"), chat.log())
        assertEquals("", chat.field.text)
        assertFalse(chat.ui.value.waiting)
        assertFalse("no words in what is printed", "Mine" in "${ChatTurn(true, "Mine")} ${chat.ui.value}")
        job.cancel()
    }

    @Test
    fun `the cursor stays where the text was refused`() = runTest {
        val (chat, job) = World(this, null).chat(signedIn = false)
        chat.type(TextFieldValue("a".repeat(500), TextRange(500)))
        chat.type(TextFieldValue("a".repeat(100) + "X" + "a".repeat(400), TextRange(101)))
        assertEquals("a".repeat(500) to 100, chat.field.text to chat.field.selection.end)
        job.cancel()
    }

    @Test
    fun `the time of the next questions, and what the field takes`() {
        assertEquals("You've used today's 5 questions. You can ask again at 13:00.", ChatText.limit(Instant.parse("2026-12-02T00:00:00Z"), ZoneOffset.ofHours(13), Locale.UK))
        fun question(before: String, text: String) = oneLine(before, text, ChatText.QUESTION_LENGTH)
        assertEquals("a b", question("", "a\r\nb"))
        assertEquals(500, question("", "x".repeat(600)).length)
        assertEquals("x".repeat(499), question("", "x".repeat(499) + "😀"))
        // Full: typing in the middle is refused, and a paste over a selection gets the room that this makes.
        val full = "a".repeat(250) + "b".repeat(250)
        assertEquals(full, question(full, "a".repeat(250) + "X" + "b".repeat(250)))
        assertEquals("a".repeat(250) + "XY" + "b".repeat(248), question(full, "a".repeat(250) + "XYZ" + "b".repeat(248)))
        val smile = "x".repeat(498) + "😀"
        assertEquals(smile, question(smile, "x".repeat(498) + "😁😀"))
    }
}

private val HttpRequestData.path get() = url.encodedPath.trimStart('/')
private val HttpRequestData.text get() = (body as? OutgoingContent.ByteArrayContent)?.bytes()?.decodeToString().orEmpty()
