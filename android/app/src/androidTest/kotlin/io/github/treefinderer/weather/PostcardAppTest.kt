package io.github.treefinderer.weather

import android.app.Activity
import android.app.Instrumentation
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Parcel
import android.view.KeyEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.treefinderer.weather.calc.PictureText
import io.github.treefinderer.weather.calc.PostcardText
import io.github.treefinderer.weather.calc.SectionId
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Pictures
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.ui.AppViewModel
import io.github.treefinderer.weather.ui.OpenSections
import io.github.treefinderer.weather.ui.WelcomeContent
import java.io.File
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val LINE = "Our first walk by the fjord"

/** Postcards on a device, with made-up data, and a made-up file manager and receiver (spec 0031). */
@RunWith(AndroidJUnit4::class)
class PostcardAppTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val application = instrumentation.targetContext.applicationContext as FakeBackendApplication
    private val backend = FakeBackend().also { application.backend = it }
    private val other = OtherAppOnThePhone(application.contentResolver)
    private val root = File(application.cacheDir, "postcards")
    private lateinit var activity: ActivityScenario<MainActivity>

    /** What Android's file screen and share sheet were asked. They don't open. */
    private val asked = mutableListOf<Intent>()

    /** The document that the user makes on the file screen, or null when they cancel. */
    private var onChoose: (name: String) -> String? = { other.create(it) }
    private val system = object : Instrumentation.ActivityMonitor() {
        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? = when (intent.action) {
            Intent.ACTION_CREATE_DOCUMENT -> {
                asked += intent
                val document = onChoose(intent.getStringExtra(Intent.EXTRA_TITLE)!!)
                Instrumentation.ActivityResult(if (document == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, document?.let { Intent().setData(Uri.parse(it)) })
            }
            Intent.ACTION_CHOOSER -> {
                asked += intent
                Instrumentation.ActivityResult(Activity.RESULT_OK, null)
            }
            else -> null
        }
    }

    @Before
    fun ready() {
        application.onDraw = {}
        instrumentation.addMonitor(system)
        other.received()
    }

    @After
    fun close() {
        application.onDraw = {}
        instrumentation.removeMonitor(system)
        if (::activity.isInitialized) activity.close()
    }

    private fun start(signedIn: Boolean = true) {
        backend.hasSession = signedIn
        application.openSections.write(OpenSections.FIRST + SectionId.PICTURES)
        instrumentation.setInTouchMode(true)
        activity = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForIdle()
    }

    private fun text(text: String) = compose.onNodeWithText(text)
    private fun button(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun title(text: String) = compose.onNode(hasText(text) and isHeading())
    private fun back() = compose.onNodeWithContentDescription("Back")
    private fun line() = compose.onNode(hasSetTextAction())
    private fun shows(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(what: () -> Boolean) = compose.waitUntil(10_000, what).also { compose.waitForIdle() }
    private val card = hasContentDescription("Weather Insights. Weather: ", substring = true)
    private fun says(): String = compose.onNode(card).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
    private fun hasCard() = compose.onAllNodes(card).fetchSemanticsNodes().isNotEmpty()
    private fun SemanticsNodeInteraction.typed() = fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun openOslo() = compose.onNode(hasText("Oslo, Oslo, Norway") and hasClickAction()).performClick()

    private fun openPostcard() {
        button(PostcardText.MAKE).performScrollTo().performClick()
        waitFor { shows(PostcardText.TITLE) && shows(PostcardText.SAVE) }
    }

    private fun makePostcard(signedIn: Boolean = true) {
        start(signedIn)
        openOslo()
        openPostcard()
        waitFor { hasCard() }
    }

    private fun write(text: String) {
        line().performScrollTo().performTextReplacement(text)
        waitFor { text in says() }
    }

    private fun press(name: String) {
        button(name).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun save() {
        press(PostcardText.SAVE)
        waitFor { shows(PostcardText.SAVE) }
    }

    private fun share(): Intent {
        val before = asked.size
        press(PostcardText.SHARE)
        waitFor { asked.size > before }
        @Suppress("DEPRECATION")
        return asked.last().getParcelableExtra(Intent.EXTRA_INTENT)!!
    }

    private fun shared(): List<File> = root.walkTopDown().filter { it.isFile }.toList()

    private fun leave(name: String) {
        compose.onNodeWithContentDescription("More options").performClick()
        // The demo's bar has one of the same name.
        compose.onAllNodes(hasText(name) and hasClickAction()).onLast().performClick()
        waitFor { shows(WelcomeContent.TITLE) }
    }

    private fun turn(landscape: Boolean) {
        val (wanted, expected) =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE to Configuration.ORIENTATION_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT to Configuration.ORIENTATION_PORTRAIT
        activity.onActivity { it.requestedOrientation = wanted }
        waitFor {
            var turned = false
            activity.onActivity { turned = it.resources.configuration.orientation == expected }
            turned
        }
    }

    // --- The right day ---

    @Test
    fun theViewersStepIsMadeAndBackReturnsToItsButton() {
        start()
        openOslo()
        repeat(2) { compose.onNodeWithContentDescription("Older picture").performScrollTo().performClick() }
        val step = "Day (12pm), Dec 26"
        compose.onNode(hasText(step) and hasAnyAncestor(hasScrollAction())).assertExists()
        openPostcard()
        title(PostcardText.TITLE).assertIsFocused()
        waitFor { hasCard() }
        val expected = "Oslo, Oslo, Norway. Saturday, Dec 26, 2026. Day (12pm) · -2°C · Thunderstorm · Wind 11 km/h. Night (12am) · -8°C · Thunderstorm · Wind 11 km/h. " +
            "Weather Insights. Weather: Open-Meteo and MET Norway. ${PictureText.CREDIT}"
        assertEquals(expected, says())
        assertTrue("the step's own picture, at its full size", backend.pictures.files.last().contains("2026-12-26/day.jpg"))
        button(PostcardText.SAVE).assertIsEnabled()
        button(PostcardText.SHARE).assertIsEnabled()
        back().performClick()
        waitFor { shows("Daily readings") }
        button(PostcardText.MAKE).assertIsDisplayed().assertIsFocused()
        compose.onNode(hasText(step) and hasAnyAncestor(hasScrollAction())).assertExists()
        assertEquals("History wasn't loaded again", 1, backend.account.historyRequests.size)
    }

    @Test
    fun theButtonWaitsForThePicturesAndADoubleTapMakesOne() {
        val pictures = CompletableDeferred<Unit>()
        backend.account.onWeather = { request ->
            flow {
                emit(Samples.weather(request.from, request.to).copy(pictures = Part.Loading))
                pictures.await()
                emit(Samples.weather(request.from, request.to))
            }
        }
        start()
        openOslo()
        button(PostcardText.MAKE).performScrollTo().assertIsNotEnabled()
        pictures.complete(Unit)
        waitFor { shows("Newer") }
        tapTwice(button(PostcardText.MAKE).performScrollTo())
        waitFor { hasCard() }
        tapTwice(back())
        waitFor { shows("Daily readings") }
        button(PostcardText.MAKE).assertExists()
    }

    private fun tapTwice(control: SemanticsNodeInteraction) {
        compose.mainClock.autoAdvance = false
        repeat(2) { control.performClick() }
        compose.mainClock.autoAdvance = true
    }

    // --- Without a picture ---

    private fun withPictures(pictures: Part<Pictures>) {
        backend.account.onWeather = { flowOf(Samples.weather(it.from, it.to).copy(pictures = pictures)) }
    }

    private fun assertWithoutPicture(message: String) {
        text(message).assertExists()
        assertFalse(says(), "NASA" in says())
        button(PostcardText.SHARE).assertIsEnabled()
        save()
        waitFor { shows(PostcardText.SAVED) }
        assertCard(other.bytes(documents.last()))
    }

    private val documents = mutableListOf<String>()

    private fun assertCard(png: ByteArray, paper: Int? = null) {
        assertArrayEquals(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()), png.copyOf(4))
        val card = BitmapFactory.decodeByteArray(png, 0, png.size)
        assertEquals(1200 to 1600, card.width to card.height)
        if (paper != null) assertEquals(paper, card.getPixel(5, 5))
    }

    @Test
    fun aDayWithoutAPictureSaysSo() {
        onChoose = { name -> other.create(name).also { documents += it } }
        withPictures(Part.Ready(Pictures(emptyList())))
        makePostcard()
        assertWithoutPicture(PostcardText.NO_PICTURE)
    }

    @Test
    fun aPictureThatCannotBeHadSaysSo() {
        onChoose = { name -> other.create(name).also { documents += it } }
        val picture = Samples.picture(Samples.oslo, LocalDate.of(2026, 12, 29), Slot.DAY)
        val states = listOf(
            "the list failed" to Part.Failed, "nothing was signed" to Part.Ready(Pictures(listOf(picture.copy(address = null)), failed = true)),
            "it wasn't signed" to Part.Ready(Pictures(listOf(picture.copy(address = null)))), "it doesn't load" to Part.Ready(Pictures(listOf(picture))),
        )
        backend.pictures.onFile = { false }
        states.forEach { (_, state) ->
            withPictures(state)
            makePostcard()
            assertWithoutPicture(PostcardText.PICTURE_FAILED)
            activity.close()
        }
    }

    @Test
    fun aPictureThatTakesTooLongIsLeftOut() {
        start()
        openOslo()
        backend.pictures.onFile = { awaitCancellation() }
        openPostcard()
        text(PostcardText.MAKING).assertIsDisplayed()
        button(PostcardText.SAVE).assertIsNotEnabled()
        button(PostcardText.SHARE).assertIsNotEnabled()
        // Typing meanwhile neither waits nor starts it again.
        line().performScrollTo().performTextInput(LINE)
        compose.waitUntil(15_000) { hasCard() }
        text(PostcardText.PICTURE_FAILED).assertExists()
        assertTrue(says(), LINE in says() && "NASA" !in says())
    }

    @Test
    fun aCardThatCannotBeDrawnCanBeTriedAgain() {
        application.onDraw = { throw OutOfMemoryError("Made up") }
        start()
        openOslo()
        openPostcard()
        waitFor { shows(PostcardText.NOT_MADE) }
        button(PostcardText.SAVE).assertIsNotEnabled()
        press("Try again")
        waitFor { shows(PostcardText.NOT_MADE) }
        application.onDraw = {}
        press("Try again")
        waitFor { hasCard() }
        assertFalse(shows(PostcardText.NOT_MADE))
        button(PostcardText.SAVE).assertIsEnabled()
    }

    // --- The user's line ---

    @Test
    fun theLineIsLimitedOutlivesATurnAndIsNowhereElse() {
        makePostcard()
        text("0 / 80").assertDoesNotExist()
        compose.onNodeWithContentDescription("0 of 80 characters").assertExists()
        line().performScrollTo().performTextReplacement("x".repeat(79) + "🌊")
        assertEquals("never half an emoji", "x".repeat(79), line().typed())
        line().performTextReplacement("y".repeat(80))
        line().performTextInput("z")
        assertEquals("y".repeat(80), line().typed())
        compose.onNodeWithContentDescription("80 of 80 characters").assertExists()
        line().performTextReplacement("a\r\nb")
        assertEquals("a b", line().typed())
        val loads = backend.pictures.files.size
        write(LINE)
        turn(landscape = true)
        assertEquals(LINE, line().typed())
        assertTrue(LINE in says())
        turn(landscape = false)
        assertTrue(LINE in says())
        assertEquals("the picture was loaded once", loads, backend.pictures.files.size)

        // Neither in what Android keeps of the screen, nor in any file.
        val state = Bundle()
        activity.onActivity { instrumentation.callActivityOnSaveInstanceState(it, state) }
        val bytes = Parcel.obtain().run { writeBundle(state); marshall().also { recycle() } }
        assertTrue("the screen's state is in it", bytes.has("postcard"))
        assertFalse("saved state", bytes.has(LINE))
        val inFiles = application.dataDir.walkTopDown().filter { it.isFile && it.canRead() && it.readBytes().has(LINE) }.toList()
        assertEquals(emptyList<File>(), inFiles)
        // The test has stopped this screen by asking for its state.
        activity.recreate()
        compose.waitForIdle()

        back().performClick()
        openPostcard()
        assertEquals("", line().typed())
        waitFor { hasCard() }
        assertFalse(LINE in says())
    }

    private fun ByteArray.has(text: String) = listOf(Charsets.UTF_8, Charsets.UTF_16LE).any { set ->
        val wanted = text.toByteArray(set)
        (0..size - wanted.size).any { from -> wanted.indices.all { this[from + it] == wanted[it] } }
    }

    // --- Save ---

    @Test
    fun aPostcardIsSavedWhereTheUserChooses() {
        makePostcard()
        write(LINE)
        // Pressed before the card has the newest line, which then goes along.
        val drawn = mutableListOf<String>()
        application.onDraw = { synchronized(drawn) { drawn += it.line } }
        line().performTextReplacement("$LINE!")
        save()
        waitFor { shows(PostcardText.SAVED) }
        val intent = asked.single()
        assertEquals("postcard-oslo-2026-12-27.png", intent.getStringExtra(Intent.EXTRA_TITLE))
        assertEquals("image/png", intent.type)
        assertEquals("$LINE!", synchronized(drawn) { drawn.last() })
        val night = application.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        assertCard(other.bytes("content://io.github.treefinderer.weather.test.files/document/postcard-oslo-2026-12-27.png"), if (night) 0xFF1E1D1B.toInt() else 0xFFFBF8F1.toInt())
        line().performTextInput("?")
        compose.waitForIdle()
        assertFalse("the message goes with a new line", shows(PostcardText.SAVED))

        // It is the user's own.
        back().performClick()
        waitFor { shows("Daily readings") }
        leave("Sign out")
        assertTrue(other.exists("postcard-oslo-2026-12-27.png"))
    }

    @Test
    fun cancellingSaysNothingAndAFailureLeavesNoFile() {
        makePostcard()
        onChoose = { null }
        save()
        button(PostcardText.SAVE).assertIsEnabled()
        listOf(PostcardText.SAVED, PostcardText.NOT_SAVED).forEach { assertFalse(shows(it)) }
        for (name in listOf("full.png", "locked.png")) {
            onChoose = { other.create(name) }
            save()
            waitFor { shows(PostcardText.NOT_SAVED) }
            assertFalse(name, other.exists(name))
        }
        onChoose = { other.create(it) }
        save()
        waitFor { shows(PostcardText.SAVED) }
        assertFalse(shows(PostcardText.NOT_SAVED))
    }

    @Test
    fun aFileFromBeforeOutlivesACardThatCannotBeDrawn() {
        makePostcard()
        val before = byteArrayOf(7, 8, 9)
        // The newest line is drawn only once the file is chosen, and that fails.
        val chosen = CountDownLatch(1)
        application.onDraw = { chosen.await(); throw OutOfMemoryError("Made up") }
        lateinit var document: String
        onChoose = { other.create("before.png", before).also { document = it; chosen.countDown() } }
        line().performScrollTo().performTextInput("a")
        press(PostcardText.SAVE)
        waitFor { shows(PostcardText.NOT_SAVED) }
        assertArrayEquals(before, other.bytes(document))
    }

    // --- Share ---

    @Test
    fun aSharedPostcardIsReadByTheAppItWentTo() {
        makePostcard()
        write(LINE)
        val send = share()
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals(setOf(Intent.EXTRA_STREAM, Intent.EXTRA_SUBJECT), send.extras!!.keySet())
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION))
        assertEquals(1, send.clipData!!.itemCount)
        assertCard(shared().single().readBytes())

        activity.onActivity { it.startActivity(Intent(send).setComponent(ComponentName("${application.packageName}.test", OtherApp::class.java.name))) }
        var received = Bundle()
        waitFor { received = other.received(); !received.isEmpty }
        assertEquals("image/png", received.getString("type"))
        assertEquals("Oslo, Sunday, Dec 27, 2026", received.getString("subject"))
        assertEquals(shared().single().length().toInt(), received.getInt("size"))
        assertEquals("after coming back it is still there", 1, shared().size)

        // The next one takes its place, at an address that the first app can't read.
        waitFor { hasCard() }
        val first = shared().single()
        val next = share()
        assertFalse(first.exists())
        assertEquals(1, shared().size)
        @Suppress("DEPRECATION")
        assertEquals(-1, other.read(next.getParcelableExtra<Uri>(Intent.EXTRA_STREAM).toString()))
    }

    @Test
    fun theSharedFileGoesWithTheSession() {
        makePostcard()
        share()
        back().performClick()
        waitFor { shows("Daily readings") }
        assertEquals(1, shared().size)
        leave("Sign out")
        assertFalse(root.exists())

        press("Explore a demo account")
        openOslo()
        openPostcard()
        waitFor { hasCard() }
        share()
        back().performClick()
        waitFor { shows("Daily readings") }
        assertEquals(1, shared().size)
        leave("Exit demo")
        assertFalse(root.exists())
    }

    @Test
    fun theSharedFileGoesWhenTheAppIsOpenedAfresh() {
        makePostcard()
        share()
        activity.recreate()
        compose.waitForIdle()
        assertEquals("not when the same screen is built again", 1, shared().size)
        activity.close()
        assertEquals("the other app can still be reading it", 1, shared().size)
        activity = ActivityScenario.launch(MainActivity::class.java)
        assertFalse(root.exists())
    }

    @Test
    fun aShareThatFailsSaysSo() {
        makePostcard()
        application.onDraw = { throw OutOfMemoryError("Made up") }
        line().performScrollTo().performTextInput("a")
        waitFor { shows(PostcardText.NOT_MADE) }
        button(PostcardText.SHARE).assertIsNotEnabled()
        application.onDraw = {}
        press("Try again")
        waitFor { hasCard() }
        // The phone lets nothing be written.
        root.deleteRecursively()
        application.cacheDir.setWritable(false)
        try {
            press(PostcardText.SHARE)
            waitFor { shows(PostcardText.NOT_SHARED) }
        } finally {
            application.cacheDir.setWritable(true)
        }
        assertEquals(emptyList<Intent>(), asked)
        share()
        assertFalse(shows(PostcardText.NOT_SHARED))
    }

    // --- Interruptions ---

    /** The session ends by itself while something is going on, as when a reply says so. */
    private fun assertEndsWhile(during: () -> Unit) {
        val ended = CompletableDeferred<Unit>()
        backend.account.onCities = { if (ended.isCompleted) Loaded.SessionEnded else Loaded.Success(CityList(TemperatureUnit.C, Samples.cities)) }
        val gate = CountDownLatch(1)
        val drawing = CountDownLatch(1)
        makePostcard()
        application.onDraw = { drawing.countDown(); gate.await() }
        during()
        drawing.await()
        instrumentation.runOnMainSync { activityViewModel().sessionEnded() }
        gate.countDown()
        waitFor { shows("Please sign in again.") }
        Thread.sleep(500)
        assertFalse(root.exists())
        assertEquals(emptyList<Intent>(), asked.filter { it.action == Intent.ACTION_CHOOSER })
    }

    private fun activityViewModel(): AppViewModel {
        lateinit var found: AppViewModel
        activity.onActivity { found = ViewModelProvider(it)[AppViewModel::class.java] }
        return found
    }

    @Test
    fun aSessionThatEndsWhileDrawingLeavesNothing() = assertEndsWhile { line().performScrollTo().performTextInput("a") }

    @Test
    fun aSessionThatEndsWhileSavingLeavesNoFile() {
        onChoose = { other.create("ended.png") }
        assertEndsWhile {
            line().performScrollTo().performTextInput("a")
            press(PostcardText.SAVE)
        }
        assertFalse(other.exists("ended.png"))
    }

    @Test
    fun aSessionThatEndsWhileSharingSharesNothing() = assertEndsWhile {
        line().performScrollTo().performTextInput("a")
        press(PostcardText.SHARE)
    }

    /** Only what Android keeps of the screen is left, as after it closed the app in the background. */
    private fun closedByAndroid() {
        val state = Bundle()
        activity.onActivity { instrumentation.callActivityOnSaveInstanceState(it, state) }
        activity.close()
        // As it comes back from the system.
        (instrumentation as FakeBackendRunner).kept = Parcel.obtain().run {
            writeBundle(state)
            setDataPosition(0)
            readBundle(MainActivity::class.java.classLoader).also { recycle() }
        }
        activity = ActivityScenario.launch(MainActivity::class.java)
    }

    @Test
    fun aPostcardThatAndroidClosedIsGone() {
        makePostcard()
        write(LINE)
        closedByAndroid()
        waitFor { shows(PostcardText.GONE) }
        title(PostcardText.TITLE).assertIsFocused()
        listOf(PostcardText.SAVE, PostcardText.SHARE, LINE).forEach { assertFalse(it, shows(it)) }
        assertFalse(hasCard())
        press(PostcardText.BACK)
        waitFor { shows(PostcardText.MAKE) }
        button(PostcardText.MAKE).assertIsDisplayed().assertIsFocused()
        openPostcard()
        waitFor { hasCard() }
        assertEquals("", line().typed())
    }

    /** History is back after Android closed the app, and waits for its pictures, which come after [body]. Then nothing has moved. */
    private fun assertStaysAfter(body: () -> Unit) {
        makePostcard()
        closedByAndroid()
        waitFor { shows(PostcardText.GONE) }
        val pictures = CompletableDeferred<Unit>()
        backend.account.onWeather = { request ->
            flow {
                emit(Samples.weather(request.from, request.to).copy(pictures = Part.Loading))
                pictures.await()
                emit(Samples.weather(request.from, request.to))
            }
        }
        press(PostcardText.BACK)
        waitFor { shows("Daily readings") }
        body()
        compose.waitForIdle()
        pictures.complete(Unit)
        waitFor { shows("Newer") }
        button(PostcardText.MAKE).assertIsEnabled().assertIsNotFocused()
    }

    @Test
    fun focusThatTheUserMovedMeanwhileStays() {
        var on = -1
        assertStaysAfter {
            instrumentation.setInTouchMode(false)
            repeat(2) { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB) }
            compose.waitForIdle()
            on = compose.onNode(isFocused()).fetchSemanticsNode().id
        }
        assertEquals(on, compose.onNode(isFocused()).fetchSemanticsNode().id)
        instrumentation.setInTouchMode(true)
    }

    /** What a real screen reader makes Compose send is sent here by hand. */
    private fun View.readerSends(type: Int) {
        @Suppress("DEPRECATION")
        parent.requestSendAccessibilityEvent(this, AccessibilityEvent.obtain(type))
    }

    private fun readerGoesTo(there: SemanticsNodeInteraction) {
        val id = there.fetchSemanticsNode().id
        activity.onReadersView {
            assertTrue(accessibilityNodeProvider.performAction(id, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null))
            readerSends(AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
        }
    }

    @Test
    fun aScreenReaderThatTheUserMovedMeanwhileStays() = withTouchExploration(compose) {
        assertStaysAfter {
            readerGoesTo(back())
            readerGoesTo(compose.onNodeWithContentDescription("Refresh"))
        }
        val id = compose.onNodeWithContentDescription("Refresh").fetchSemanticsNode().id
        activity.onReadersView { assertTrue(accessibilityNodeProvider.createAccessibilityNodeInfo(id)!!.isAccessibilityFocused) }
    }

    /** As TalkBack does: it goes with the leaving screen, and once that is gone it starts at the top of this one. */
    @Test
    fun backMovesAScreenReaderToTheButton() = withTouchExploration(compose) {
        makePostcard()
        compose.mainClock.autoAdvance = false
        back().performClick()
        fun isThere(node: SemanticsNodeInteraction): Boolean {
            val id = runCatching { node.fetchSemanticsNode().id }.getOrNull() ?: return false
            var there = false
            activity.onReadersView { there = accessibilityNodeProvider.createAccessibilityNodeInfo(id) != null }
            return there
        }
        var frames = 0
        while (!isThere(button(PostcardText.MAKE)) && frames++ < 200) compose.mainClock.advanceTimeByFrame()
        assertTrue("the postcard's screen has covered it for $frames frames", frames in 20..199)
        repeat(6) { compose.mainClock.advanceTimeByFrame() }
        readerGoesTo(back())
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val id = button(PostcardText.MAKE).fetchSemanticsNode().id
        activity.onReadersView { assertTrue(accessibilityNodeProvider.createAccessibilityNodeInfo(id)!!.isAccessibilityFocused) }
    }

    @Test
    fun aPressWithAScreenReaderMeanwhileKeepsTheFocusAway() = withTouchExploration(compose) {
        assertStaysAfter { activity.onReadersView { readerSends(AccessibilityEvent.TYPE_VIEW_CLICKED) } }
    }

    // --- Light and dark ---

    private fun shell(command: String): String =
        android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { String(it.readBytes()) }

    private fun night(): Boolean {
        var night = false
        activity.onActivity { night = it.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES }
        return night
    }

    /** Whether the card on the screen has this paper, left of its texts. A screen capture can be off by a step. */
    private fun paperShown(paper: Int): Boolean {
        val shown = compose.onNode(card).performScrollTo().captureToImage().asAndroidBitmap()
        val pixel = shown.getPixel(shown.width / 60, shown.height / 2)
        return listOf(16, 8, 0).all { kotlin.math.abs((pixel shr it and 0xFF) - (paper shr it and 0xFF)) <= 2 }
    }

    @Test
    fun aLightOrDarkChangeKeepsTheLineAndRedrawsTheCard() {
        // Before Android 10 the phone has no setting for it.
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 29)
        val before = shell("cmd uimode night").substringAfter(": ").trim()
        try {
            shell("cmd uimode night no")
            makePostcard()
            write(LINE)
            val loads = backend.pictures.files.size
            for ((mode, paper) in listOf("yes" to 0xFF1E1D1B.toInt(), "no" to 0xFFFBF8F1.toInt())) {
                shell("cmd uimode night $mode")
                waitFor { night() == (mode == "yes") }
                waitFor { hasCard() && paperShown(paper) }
                assertEquals(LINE, line().typed())
                assertTrue(LINE in says())
            }
            assertEquals("the picture was loaded once", loads, backend.pictures.files.size)
        } finally {
            shell("cmd uimode night $before")
        }
    }

    // --- The file screen outlives the app ---

    private fun Bundle.find(key: String): Bundle? = if (containsKey(key)) this else {
        @Suppress("DEPRECATION")
        keySet().firstNotNullOfOrNull { (get(it) as? Bundle)?.find(key) }
    }

    /** Android closes the app while its file screen is open, and hands what the user chose there to the restored one. */
    private fun chosenAfterAndroidClosedTheApp(document: () -> String) {
        makePostcard()
        instrumentation.removeMonitor(system)
        // Holds the file screen back, and gives no answer.
        val screen = Instrumentation.ActivityMonitor(android.content.IntentFilter(Intent.ACTION_CREATE_DOCUMENT, "image/png"), null, true)
        instrumentation.addMonitor(screen)
        try {
            press(PostcardText.SAVE)
            assertEquals(1, screen.hits)
            val state = Bundle()
            activity.onActivity { instrumentation.callActivityOnSaveInstanceState(it, state) }
            // The number under which Android will hand back the answer.
            val registry = state.find("KEY_COMPONENT_ACTIVITY_LAUNCHED_KEYS")!!
            val launched = registry.getStringArrayList("KEY_COMPONENT_ACTIVITY_LAUNCHED_KEYS")!!.single()
            val at = registry.getStringArrayList("KEY_COMPONENT_ACTIVITY_REGISTERED_KEYS")!!.indexOf(launched)
            val code = registry.getIntegerArrayList("KEY_COMPONENT_ACTIVITY_REGISTERED_RCS")!![at]
            activity.close()
            (instrumentation as FakeBackendRunner).kept = Parcel.obtain().run {
                writeBundle(state)
                setDataPosition(0)
                readBundle(MainActivity::class.java.classLoader).also { recycle() }
            }
            activity = ActivityScenario.launch(MainActivity::class.java)
            waitFor { shows(PostcardText.GONE) }
            val chosen = Intent().setData(Uri.parse(document()))
            activity.onActivity { assertTrue(it.activityResultRegistry.dispatchResult(code, Activity.RESULT_OK, chosen)) }
            compose.waitForIdle()
        } finally {
            instrumentation.removeMonitor(screen)
        }
    }

    @Test
    fun aNewFileChosenAfterAndroidClosedTheAppIsDeleted() {
        chosenAfterAndroidClosedTheApp { other.create("restored.png") }
        waitFor { !other.exists("restored.png") }
        assertTrue(shows(PostcardText.GONE))
        assertFalse(shows(PostcardText.SAVED))
    }

    @Test
    fun anOlderFileChosenAfterAndroidClosedTheAppStays() {
        val before = byteArrayOf(7, 8, 9)
        lateinit var document: String
        chosenAfterAndroidClosedTheApp { other.create("restored-before.png", before).also { document = it } }
        Thread.sleep(1_000)
        assertArrayEquals(before, other.bytes(document))
    }

    // --- Keyboard ---

    @Test
    fun everythingWorksFromTheKeyboard() {
        makePostcard()
        instrumentation.setInTouchMode(false)
        fun key(code: Int) {
            instrumentation.sendKeyDownUpSync(code)
            compose.waitForIdle()
        }
        fun tabTo(there: SemanticsNodeInteraction) {
            repeat(8) {
                if (runCatching { there.assertIsFocused() }.isSuccess) return
                key(KeyEvent.KEYCODE_TAB)
            }
            there.assertIsFocused()
        }
        tabTo(line())
        line().performTextInput(LINE)
        // Enter in the field is Done.
        line().performImeAction()
        tabTo(button(PostcardText.SAVE))
        key(KeyEvent.KEYCODE_ENTER)
        waitFor { shows(PostcardText.SAVED) }
        button(PostcardText.SAVE).assertIsFocused()
        key(KeyEvent.KEYCODE_TAB)
        button(PostcardText.SHARE).assertIsFocused().assertIsDisplayed()
        key(KeyEvent.KEYCODE_ENTER)
        waitFor { asked.any { it.action == Intent.ACTION_CHOOSER } }
        button(PostcardText.SHARE).assertIsFocused()
        assertNull(asked.last().getStringExtra(Intent.EXTRA_TEXT))
        instrumentation.setInTouchMode(true)
    }
}
