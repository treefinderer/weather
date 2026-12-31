package io.github.treefinderer.weather.ui

import androidx.lifecycle.SavedStateHandle
import io.github.treefinderer.weather.FakeBackend
import io.github.treefinderer.weather.FakeMemory
import io.github.treefinderer.weather.FakePostcardFiles
import io.github.treefinderer.weather.FakePictures
import io.github.treefinderer.weather.FakeSections
import io.github.treefinderer.weather.Samples
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.data.MemoryStore
import io.github.treefinderer.weather.data.MockServer
import io.github.treefinderer.weather.data.SupabaseBackend
import io.github.treefinderer.weather.data.isRefresh
import io.github.treefinderer.weather.data.json
import io.github.treefinderer.weather.data.sessionJson
import io.github.treefinderer.weather.data.storedSession
import io.github.treefinderer.weather.model.CardWeather
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.TemperatureUnit
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setMain() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMain() = Dispatchers.resetMain()

    private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher, testBody = body)

    private fun TestScope.signedOut(backend: FakeBackend) = AppViewModel(backend, SavedStateHandle(), FakeSections(), FakeMemory(), FakePostcardFiles()).also { advanceUntilIdle() }

    // --- Sign in, through the real data layer and mocked HTTP ---

    @Test
    fun `each sign-in failure shows its message and frees the button`() = test {
        val server = MockServer(dispatcher)
        val app = AppViewModel(SupabaseBackend(server.engine, MemoryStore().sessions, background = dispatcher, writeEngine = server.engine, pictures = FakePictures()), SavedStateHandle(), FakeSections(), FakeMemory(), FakePostcardFiles())
        advanceUntilIdle()
        assertEquals(Session.SignedOut, app.session.value)

        fun tryWith(expected: String) {
            app.signIn("person@example.com", "Secret12345")
            runCurrent()
            assertTrue(app.signIn.value.signingIn)
            advanceUntilIdle()
            assertEquals(expected, app.signIn.value.errorText)
            assertFalse(app.signIn.value.busy)
            assertEquals(Session.SignedOut, app.session.value)
        }
        // The replies take a moment, so the busy state can be seen.
        server.respondTo = { delay(100); json("""{"error_code":"invalid_credentials","msg":"Invalid login credentials"}""", 400) }
        tryWith("Email or password is incorrect.")
        server.respondTo = { delay(100); json("""{"error_code":"email_not_confirmed","msg":"Email not confirmed"}""", 400) }
        tryWith("Please confirm your email first.")
        server.respondTo = { delay(100); throw IOException("offline") }
        tryWith("Can't reach the server. Check your connection and try again.")
        server.respondTo = { awaitCancellation() }
        tryWith("Can't reach the server. Check your connection and try again.")
        server.respondTo = { delay(100); json("""{"error_code":"unexpected_failure","msg":"Something broke"}""", 500) }
        tryWith("Something broke")
    }

    @Test
    fun `the button stays busy until 20 seconds have passed`() = test {
        val server = MockServer(dispatcher).apply { respondTo = { awaitCancellation() } }
        val app = AppViewModel(SupabaseBackend(server.engine, MemoryStore().sessions, background = dispatcher, writeEngine = server.engine, pictures = FakePictures()), SavedStateHandle(), FakeSections(), FakeMemory(), FakePostcardFiles())
        advanceUntilIdle()
        app.signIn("person@example.com", "Secret12345")
        advanceTimeBy(19_900)
        assertTrue(app.signIn.value.signingIn)
        advanceTimeBy(200)
        assertFalse(app.signIn.value.busy)
    }

    @Test
    fun `a double tap sends one request`() = test {
        val server = MockServer(dispatcher).apply { respondTo = { if ("token" in it.url.encodedPath) json(sessionJson()) else json("[]") } }
        val app = AppViewModel(SupabaseBackend(server.engine, MemoryStore().sessions, background = dispatcher, writeEngine = server.engine, pictures = FakePictures()), SavedStateHandle(), FakeSections(), FakeMemory(), FakePostcardFiles())
        advanceUntilIdle()
        repeat(2) { app.signIn(" person@example.com ", "Secret12345") }
        advanceUntilIdle()
        assertEquals(1, server.paths().count { it == "/auth/v1/token" })
        assertTrue(app.session.value is Session.Open)
    }

    @Test
    fun `an empty field sends nothing`() = test {
        val backend = FakeBackend()
        val app = signedOut(backend)
        listOf("" to "x", "a@b.c" to "", "  " to "").forEach { (email, password) ->
            app.signIn(email, password)
            advanceUntilIdle()
            assertEquals("Enter your email and password.", app.signIn.value.errorText)
        }
        assertEquals(0, backend.signInRequests)
    }

    // --- Session ---

    @Test
    fun `a stored session never shows Sign in, even offline`() = test {
        val server = MockServer(dispatcher).apply { respondTo = { throw IOException("offline") } }
        val store = MemoryStore(storedSession(Instant.now().minusSeconds(60)))
        val seen = mutableListOf<Session>()
        val app = AppViewModel(SupabaseBackend(server.engine, store.sessions, background = dispatcher, writeEngine = server.engine, pictures = FakePictures()), SavedStateHandle(), FakeSections(), FakeMemory(), FakePostcardFiles())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { app.session.collect { seen += it } }
        advanceUntilIdle()
        assertFalse(Session.SignedOut in seen)
        assertTrue(app.session.value is Session.Open)
        assertTrue(app.cities.value.failed)
    }

    @Test
    fun `a rejected refresh token returns to Sign in with its message`() = test {
        val server = MockServer(dispatcher).apply {
            respondTo = { if (it.isRefresh) json("""{"error_code":"refresh_token_not_found","msg":"Invalid Refresh Token"}""", 400) else json("[]") }
        }
        val store = MemoryStore(storedSession(Instant.now().minusSeconds(60)))
        val app = AppViewModel(SupabaseBackend(server.engine, store.sessions, background = dispatcher, writeEngine = server.engine, pictures = FakePictures()), SavedStateHandle(), FakeSections(), FakeMemory(), FakePostcardFiles())
        advanceUntilIdle()
        assertEquals(Session.SignedOut, app.session.value)
        assertEquals("Please sign in again.", app.signIn.value.errorText)
        assertNull(store.text)
    }

    @Test
    fun `sign-out returns to Sign in at once and drops the data, even when its request fails`() = test {
        val server = MockServer(dispatcher)
        val store = MemoryStore(storedSession(Instant.now().plusSeconds(3000)))
        val app = AppViewModel(SupabaseBackend(server.engine, store.sessions, background = dispatcher, writeEngine = server.engine, pictures = FakePictures()), SavedStateHandle(), FakeSections(), FakeMemory(), FakePostcardFiles())
        advanceUntilIdle()
        assertTrue(app.cities.value.list != null)
        server.respondTo = { awaitCancellation() }
        app.signOut()
        assertEquals(Session.SignedOut, app.session.value)
        assertNull(app.cities.value.list)
        advanceUntilIdle()
        assertNull(store.text)
        assertNull(app.signIn.value.error)
    }

    // --- Demo ---

    @Test
    fun `the demo opens with its cities and never signs in or out`() = test {
        val backend = FakeBackend()
        val app = signedOut(backend)
        app.openDemo()
        assertTrue(app.signIn.value.openingDemo)
        advanceUntilIdle()
        assertTrue((app.session.value as Session.Open).demo)
        assertEquals(Samples.cities.map { it.city }, app.cities.value.list?.cities?.map { it.city })
        app.exitDemo()
        advanceUntilIdle()
        assertEquals(Session.SignedOut, app.session.value)
        assertEquals(CitiesUi(), app.cities.value)
        assertEquals(listOf(0, 0, 0), listOf(backend.account.citiesRequests, backend.signInRequests, backend.signOutRequests))
    }

    @Test
    fun `a failed demo stays on Sign in`() = test {
        val backend = FakeBackend().apply { demo.onCities = { Loaded.Failed } }
        val app = signedOut(backend)
        app.openDemo()
        advanceUntilIdle()
        assertTrue(app.signIn.value.demoFailed)
        assertEquals(Session.SignedOut, app.session.value)
    }

    @Test
    fun `every sign-in and demo has a new id, but a restored session keeps its own`() = test {
        val saved = SavedStateHandle()
        val backend = FakeBackend()
        val app = AppViewModel(backend, saved, FakeSections(), FakeMemory(), FakePostcardFiles())
        advanceUntilIdle()
        app.openDemo()
        advanceUntilIdle()
        val demo = (app.session.value as Session.Open).id
        app.exitDemo()
        app.signIn("a@b.c", "x")
        advanceUntilIdle()
        val account = (app.session.value as Session.Open).id
        assertNotEquals(demo, account)
        val restarted = AppViewModel(backend.apply { hasSession = true }, saved, FakeSections(), FakeMemory(), FakePostcardFiles())
        advanceUntilIdle()
        assertEquals(Session.Open(demo = false, id = account), restarted.session.value)
    }

    // --- Your cities ---

    @Test
    fun `a failed refresh keeps the list, and a later one clears the error`() = test {
        val backend = FakeBackend().apply { hasSession = true }
        val app = signedOut(backend)
        val works = backend.account.onCities
        backend.account.onCities = { Loaded.Failed }
        app.loadCities()
        advanceUntilIdle()
        assertTrue(app.cities.value.failed)
        assertEquals(Samples.cities.map { it.city }, app.cities.value.list?.cities?.map { it.city })
        backend.account.onCities = works
        app.loadCities()
        advanceUntilIdle()
        assertFalse(app.cities.value.failed)
    }

    @Test
    fun `coming back reloads only after more than 50 minutes`() = test {
        var time = Instant.parse("2026-12-29T10:00:00Z")
        val backend = FakeBackend().apply { hasSession = true }
        val app = AppViewModel(backend, SavedStateHandle(), FakeSections(), FakeMemory(), FakePostcardFiles()) { time }
        advanceUntilIdle()
        time = time.plusSeconds(3000)
        app.citiesShown()
        advanceUntilIdle()
        assertEquals(1, backend.account.citiesRequests)
        time = time.plusSeconds(1)
        app.citiesShown()
        advanceUntilIdle()
        assertEquals(2, backend.account.citiesRequests)
    }

    @Test
    fun `the cards' ended addresses are asked for again at the next return after a failure`() = test {
        var time = Instant.parse("2026-12-29T10:00:00Z")
        val backend = FakeBackend().apply { hasSession = true }
        val works = backend.account.onCities
        val app = AppViewModel(backend, SavedStateHandle(), FakeSections(), FakeMemory(), FakePostcardFiles()) { time }
        advanceUntilIdle()
        fun back() = app.citiesShown().also { advanceUntilIdle() }
        backend.account.onCities = { Loaded.Failed }
        time = time.plusSeconds(600)
        app.loadCities()
        advanceUntilIdle()
        back()
        assertEquals("they still work", 2, backend.account.citiesRequests)
        time = time.plusSeconds(3001)
        back()
        back()
        assertEquals(4, backend.account.citiesRequests)
        backend.account.onCities = works
        back()
        back()
        assertEquals(5, backend.account.citiesRequests)
    }

    @Test
    fun `a reply after signing out is dropped`() = test {
        val reply = CompletableDeferred<Loaded<CityList>>()
        val backend = FakeBackend().apply { hasSession = true; account.onCities = { reply.await() } }
        val app = signedOut(backend)
        app.signOut()
        reply.complete(Loaded.Success(CityList(TemperatureUnit.C, Samples.cities)))
        advanceUntilIdle()
        assertEquals(CitiesUi(), app.cities.value)
    }

    // --- Cards' optional lines (spec 0029) ---

    @Test
    fun `the list shows before its optional lines, and a refresh keeps those it can't read`() = test {
        val works = Samples::cardWeather
        val backend = FakeBackend().apply { hasSession = true; account.onCardWeather = { delay(1_000); works(it) } }
        val app = AppViewModel(backend, SavedStateHandle(), FakeSections(), FakeMemory(), FakePostcardFiles())
        fun oslo() = app.cities.value.list!!.cities.first().weather
        advanceTimeBy(500)
        assertEquals(CardWeather(), oslo())
        assertFalse(app.cities.value.loading)
        advanceUntilIdle()
        assertEquals(works(Samples.oslo), oslo())

        backend.account.onCardWeather = { delay(1_000); works(it).copy(air = null) }
        app.loadCities()
        advanceTimeBy(500)
        assertEquals("nothing flickers", works(Samples.oslo), oslo())
        advanceUntilIdle()
        assertEquals(works(Samples.oslo), oslo())
    }

    @Test
    fun `a second load doesn't wait for the first one's optional lines`() = test {
        val backend = FakeBackend().apply { hasSession = true; account.onCardWeather = { awaitCancellation() } }
        val app = signedOut(backend)
        backend.account.onCardWeather = { Samples.cardWeather(it) }
        assertTrue(app.loadCities().await() is Loaded.Success)
        advanceUntilIdle()
        assertEquals(2, backend.account.citiesRequests)
        assertEquals(Samples.cardWeather(Samples.oslo), app.cities.value.list!!.cities.first().weather)
    }

    @Test
    fun `kept pictures go at every end of a session, and when none is restored`() = test {
        val backend = FakeBackend()
        val app = signedOut(backend)
        assertEquals("left from before the app was closed", 1, backend.pictures.clears)
        app.openDemo()
        advanceUntilIdle()
        assertEquals(1, backend.pictures.clears)
        app.exitDemo()
        assertEquals(2, backend.pictures.clears)
        app.signIn("a@example.com", "x")
        advanceUntilIdle()
        app.signOut()
        assertEquals("before the server has answered", 3, backend.pictures.clears)
        advanceUntilIdle()
        app.signIn("a@example.com", "x")
        advanceUntilIdle()
        app.sessionEnded()
        assertEquals(4, backend.pictures.clears)

        val restored = FakeBackend().apply { hasSession = true }
        signedOut(restored)
        assertEquals("the same session goes on", 0, restored.pictures.clears)
    }

    // --- Postcards (spec 0031) ---

    private fun TestScope.withFiles(files: FakePostcardFiles, backend: FakeBackend = FakeBackend().apply { hasSession = true }) =
        AppViewModel(backend, SavedStateHandle(), FakeSections(), FakeMemory(), files).also { advanceUntilIdle() }

    @Test
    fun `the shared postcard goes at every end of a session, and when none is restored`() = test {
        val files = FakePostcardFiles()
        val app = withFiles(files, FakeBackend())
        assertEquals(1, files.clears)
        app.openDemo()
        advanceUntilIdle()
        assertEquals(1, files.clears)
        app.exitDemo()
        assertEquals(2, files.clears)
        app.signIn("a@example.com", "x")
        advanceUntilIdle()
        app.signOut()
        assertEquals("before the server has answered", 3, files.clears)
        advanceUntilIdle()
        app.signIn("a@example.com", "x")
        advanceUntilIdle()
        app.sessionEnded()
        assertEquals(4, files.clears)

        val restored = FakePostcardFiles()
        withFiles(restored)
        assertEquals("the same session goes on", 0, restored.clears)
    }

    @Test
    fun `a document that nobody waits for is deleted`() = test {
        val files = FakePostcardFiles()
        val postcards = withFiles(files).postcards
        postcards.documentChosen(null)
        postcards.documentChosen("content://after a restart")
        val got = mutableListOf<String?>()
        val wait: (String?) -> Unit = { got += it }
        postcards.awaitDocument(wait)
        postcards.documentChosen("content://wanted")
        postcards.awaitDocument(wait)
        postcards.stopWaiting(wait)
        postcards.documentChosen("content://the screen is gone")
        advanceUntilIdle()
        assertEquals(listOf<String?>("content://wanted"), got)
        assertEquals(listOf("content://after a restart", "content://the screen is gone"), files.discarded)
    }

    @Test
    fun `a session's end stops a save, and keeps nothing for the next one`() = test {
        val files = FakePostcardFiles()
        val app = withFiles(files)
        var stopped = false
        var done = false
        files.onSave = { try { awaitCancellation() } finally { stopped = true } }
        app.postcards.save("content://a", { true }) { done = true }
        app.postcards.awaitDocument { error("too late") }
        advanceUntilIdle()
        app.signOut()
        advanceUntilIdle()
        assertTrue(stopped)
        assertFalse(done)
        assertNull(app.postcards.take())
        app.postcards.documentChosen("content://late")
        app.openDemo()
        advanceUntilIdle()
        assertEquals(listOf("content://late"), files.discarded)
        files.onSave = { true }
        app.postcards.save("content://b", { true }) { done = it }
        advanceUntilIdle()
        assertTrue("the next session can save", done)
    }

    @Test
    fun `a card keeps its picture when a refresh can't read it`() = test {
        val backend = FakeBackend().apply { hasSession = true }
        val app = signedOut(backend)
        fun picture() = app.cities.value.list!!.cities[0].weather.picture
        val before = picture()
        assertTrue((before as Part.Ready).value != null)
        backend.account.onCardWeather = { Samples.cardWeather(it).copy(picture = Part.Failed) }
        app.loadCities()
        advanceUntilIdle()
        assertEquals(before, picture())
        backend.account.onCardWeather = { Samples.cardWeather(it).copy(picture = Part.Ready(null)) }
        app.loadCities()
        advanceUntilIdle()
        assertEquals("a newer answer counts", Part.Ready(null), picture())
    }

    @Test
    fun `opening Sign in clears an old message`() = test {
        val app = signedOut(FakeBackend())
        app.signIn("", "")
        advanceUntilIdle()
        assertEquals(SignInError.EMPTY, app.signIn.value.error)
        app.signInOpened()
        assertNull(app.signIn.value.error)
    }
}
