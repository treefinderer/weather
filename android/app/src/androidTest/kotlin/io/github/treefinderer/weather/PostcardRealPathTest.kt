package io.github.treefinderer.weather

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.treefinderer.weather.calc.PictureText
import io.github.treefinderer.weather.calc.PostcardText
import io.github.treefinderer.weather.calc.SectionId
import io.github.treefinderer.weather.data.CachedPictures
import io.github.treefinderer.weather.data.SessionStore
import io.github.treefinderer.weather.data.SupabaseBackend
import io.github.treefinderer.weather.data.fullSize
import io.github.treefinderer.weather.data.request
import io.github.treefinderer.weather.model.Picture
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.ui.OpenSections
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.time.LocalDate
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val TYPED = "Zebra-quince by the fjord"

/**
 * A postcard's picture through the app's own data layer and picture store, with a made-up server behind them: every
 * request the app makes is seen here (spec 0031).
 */
@RunWith(AndroidJUnit4::class)
class PostcardRealPathTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val application = instrumentation.targetContext.applicationContext as FakeBackendApplication
    private val folder = File(application.cacheDir, "pictures")
    private val other = OtherAppOnThePhone(application.contentResolver)
    private var activity: ActivityScenario<MainActivity>? = null

    /** Wider than the screen's copy would be, in one colour. */
    private val jpeg = ByteArrayOutputStream().also { out ->
        Bitmap.createBitmap(1600, 1600, Bitmap.Config.ARGB_8888).apply { eraseColor(PICTURE) }.compress(Bitmap.CompressFormat.JPEG, 95, out)
    }.toByteArray()
    private var picture: () -> Pair<Int, ByteArray> = { 200 to jpeg }
    private var offline = false

    /** All of each request as text: method, address, headers and body. */
    private val requests = mutableListOf<String>()
    private val engine = MockEngine { request ->
        val body = String(request.body.toByteArray())
        synchronized(requests) { requests += "${request.method.value} ${request.url} ${request.headers.entries()} $body" }
        if (offline) throw IOException("Made up: offline")
        when {
            request.url.host == "pictures.example" -> picture().let { (status, bytes) -> respond(bytes, HttpStatusCode.fromValue(status)) }
            request.url.encodedPath != "/functions/v1/demo" || request.method != HttpMethod.Get -> respond("{}", HttpStatusCode.NotFound)
            "city" in request.url.parameters -> respond("""{"readings":[$readings],"air":[],"pictures":[${shot("day")},${shot("night")}]}""")
            else -> respond("""{"cities":[{"id":5,"name":"Oslo","admin1":"Oslo","country":"Norway","timezone":"Europe/Oslo","lat":59.9,"lon":10.7,"readings":[$readings]}]}""")
        }
    }

    private val readings get() = listOf("day" to 4, "night" to -3).joinToString(",") { (slot, degrees) ->
        """{"source":"met-norway","slot":"$slot","local_date":"2026-12-28","temperature_c":$degrees,"weather_code":"cloudy"}"""
    }

    private fun shot(slot: String) =
        """{"slot":"$slot","local_date":"2026-12-28","layer":"TrueColor","url":"https://pictures.example/$slot.jpg?token=1"}"""

    private fun address(token: Int) =
        Picture(Slot.DAY, LocalDate.of(2026, 12, 28), "TrueColor", null, "demo/5/2026-12-28/day", "https://pictures.example/day.jpg?token=$token")

    private fun asked(part: String) = synchronized(requests) { requests.count { part in it } }

    private val system = object : Instrumentation.ActivityMonitor() {
        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? = when (intent.action) {
            Intent.ACTION_CREATE_DOCUMENT -> Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.parse(other.create("real.png"))))
            Intent.ACTION_CHOOSER -> Instrumentation.ActivityResult(Activity.RESULT_OK, null)
            else -> null
        }
    }

    @Before
    fun ready() {
        folder.deleteRecursively()
        application.onDraw = {}
        instrumentation.addMonitor(system)
    }

    @After
    fun close() {
        instrumentation.removeMonitor(system)
        activity?.close()
        application.backend = FakeBackend()
        folder.deleteRecursively()
        File(application.cacheDir, "postcards").deleteRecursively()
    }

    private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    private fun button(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun waitFor(what: () -> Boolean) = compose.waitUntil(10_000, what).also { compose.waitForIdle() }
    private val card = hasContentDescription("Weather Insights. Weather: ", substring = true)
    private fun says() = compose.onNode(card).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()

    /** The app on its real data layer, in the demo, at Oslo's History with its picture on show. */
    private fun openHistory() {
        application.backend = SupabaseBackend(
            engine, SessionStore(read = { null }, write = {}), writeEngine = engine, pictures = CachedPictures(application, engine),
        )
        application.openSections.write(OpenSections.FIRST + SectionId.PICTURES)
        instrumentation.setInTouchMode(true)
        activity = ActivityScenario.launch(MainActivity::class.java)
        waitFor { shows("Explore a demo account") }
        button("Explore a demo account").performScrollTo().performClick()
        waitFor { compose.onAllNodes(hasText("Oslo, Oslo, Norway") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("Oslo, Oslo, Norway") and hasClickAction()).performClick()
        waitFor { shows(PostcardText.MAKE) }
    }

    private fun openPostcard() {
        button(PostcardText.MAKE).performScrollTo().performClick()
        waitFor { compose.onAllNodes(card).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun savedCard(): Bitmap {
        button(PostcardText.SAVE).performScrollTo().performClick()
        waitFor { shows(PostcardText.SAVED) }
        val bytes = other.bytes("content://io.github.treefinderer.weather.test.files/document/real.png")
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private fun assertHasPicture(card: Bitmap) {
        val middle = card.getPixel(600, 600)
        listOf<(Int) -> Int>(Color::red, Color::green, Color::blue).forEach { assertTrue(Integer.toHexString(middle), abs(it(middle) - it(PICTURE)) <= 4) }
        assertTrue(says(), PictureText.CREDIT in says())
    }

    @Test
    fun theTypedLineIsInNoRequest() {
        openHistory()
        openPostcard()
        compose.onNode(hasSetTextAction()).performScrollTo().performTextReplacement(TYPED)
        waitFor { TYPED in says() }
        assertHasPicture(savedCard())
        button(PostcardText.SHARE).performScrollTo().performClick()
        compose.waitForIdle()
        Thread.sleep(1_000)
        val all = synchronized(requests) { requests.toList() }
        assertTrue(all.toString(), all.size >= 3)
        assertTrue("only reads: $all", all.all { it.startsWith("GET ") })
        all.forEach { request ->
            val plain = URLDecoder.decode(request.replace("+", "%2B"), "UTF-8")
            listOf("Zebra", "quince", "fjord").forEach { assertFalse(plain, plain.contains(it, ignoreCase = true)) }
        }
    }

    @Test
    fun aPictureAlreadyOnThePhoneIsUsedOfflineAfterItsAddressExpired() {
        openHistory()
        waitFor { asked("pictures.example") > 0 }
        Thread.sleep(1_000)
        val before = asked("pictures.example")
        offline = true
        openPostcard()
        assertFalse(shows(PostcardText.PICTURE_FAILED))
        assertHasPicture(savedCard())
        assertEquals("nothing was asked for again", before, asked("pictures.example"))
    }

    @Test
    fun aCorruptImageFileSaysThePictureCouldNotBeAdded() {
        picture = { 200 to "not a picture".toByteArray() }
        openHistory()
        openPostcard()
        assertTrue(shows(PostcardText.PICTURE_FAILED))
        assertFalse(says(), "NASA" in says())
        val saved = savedCard()
        assertEquals(1200 to 1600, saved.width to saved.height)
        assertNotEquals(PICTURE, saved.getPixel(600, 600))
    }

    // --- The loader itself ---

    @Test
    fun theCardGetsTheFullPictureNotTheScreensCopyAndNoHardwareBitmap() = runBlocking {
        val store = CachedPictures(application, engine)
        // The viewer's copy comes first, small and in memory.
        store.loader.execute(address(1).request(application).newBuilder().size(100, 100).build())
        val full = store.loader.fullSize(application, address(1))!!
        assertEquals(1600 to 1600, full.width to full.height)
        assertNotEquals(Bitmap.Config.HARDWARE, full.config)
        assertEquals(1, asked("pictures.example"))
        store.clear()
    }

    @Test
    fun theFullPictureComesFromThePhoneAlsoAfterARestartAndAnExpiredAddress() = runBlocking {
        val store = CachedPictures(application, engine)
        assertNotNull(store.loader.fullSize(application, address(1)))
        picture = { 403 to "{}".toByteArray() }
        offline = true
        assertNotNull(CachedPictures(application, engine).loader.fullSize(application, address(2)))
        assertEquals(1, asked("pictures.example"))
        store.clear()
        assertNull("nothing is left to use", store.loader.fullSize(application, address(3)))
        store.clear()
    }

    private companion object {
        val PICTURE = Color.rgb(40, 140, 90)
    }
}
