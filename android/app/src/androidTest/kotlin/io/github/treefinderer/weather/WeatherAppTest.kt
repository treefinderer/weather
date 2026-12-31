package io.github.treefinderer.weather

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.DatePicker
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.children
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.matcher.RootMatchers
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.treefinderer.weather.calc.Activity as RememberedActivity
import io.github.treefinderer.weather.calc.Format
import io.github.treefinderer.weather.calc.Moment
import io.github.treefinderer.weather.calc.PictureText
import io.github.treefinderer.weather.calc.SectionId
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.data.PlayerFiles
import io.github.treefinderer.weather.data.SignInResult
import io.github.treefinderer.weather.model.AirPeriod
import io.github.treefinderer.weather.model.AirReading
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Pictures
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.model.Weather
import io.github.treefinderer.weather.model.Webcam
import io.github.treefinderer.weather.ui.OpenSections
import io.github.treefinderer.weather.ui.WelcomeContent
import io.github.treefinderer.weather.ui.playerView
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The screens on a device, with made-up data (spec 0013, criteria 9 and 11, and spec 0029, phases 1 to 3). */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class WeatherAppTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val application = instrumentation.targetContext.applicationContext as FakeBackendApplication
    private val backend = FakeBackend().also { application.backend = it }
    private val today = LocalDate.of(2026, 12, 29)
    private lateinit var activity: ActivityScenario<MainActivity>

    /** Addresses sent to the browser, which doesn't open. */
    private val opened = mutableListOf<String?>()
    private val browser = object : Instrumentation.ActivityMonitor() {
        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            if (intent.action != Intent.ACTION_VIEW) return null
            opened += intent.dataString
            return Instrumentation.ActivityResult(Activity.RESULT_OK, null)
        }
    }

    private fun start(signedIn: Boolean = true) {
        backend.hasSession = signedIn
        application.openSections.write(OpenSections.FIRST)
        application.exploreMemory.activity = RememberedActivity.RUN
        application.exploreMemory.score = null
        instrumentation.addMonitor(browser)
        activity = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForIdle()
    }

    @After
    fun close() {
        instrumentation.removeMonitor(browser)
        if (::activity.isInitialized) activity.close()
    }

    private fun text(text: String) = compose.onNodeWithText(text)
    private fun described(text: String) = compose.onNodeWithContentDescription(text, substring = true)
    private fun button(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun openOslo() = compose.onNode(hasText("Oslo, Oslo, Norway") and hasClickAction()).performClick()

    /** Signed out, from Welcome's bar to the form. */
    private fun startAtSignIn() {
        start(signedIn = false)
        compose.onAllNodes(hasText("Sign in") and hasClickAction())[0].performClick()
        compose.onNode(hasSetTextAction() and hasText("Email")).assertIsDisplayed()
    }

    private fun assertOnWelcome() = text(WelcomeContent.TITLE).assertIsDisplayed()
    private fun row(name: String) = compose.onNode(hasContentDescription(if (name.endsWith("?")) name else "$name.", substring = true) and hasStateDescription())
    private fun hasStateDescription() = SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription) and isHeading()
    private fun chart() = described("Day and night temperature, ")

    // --- Welcome ---

    @Test
    fun welcomeOpensFirstAndSignInGoesBackToIt() {
        startAtSignIn()
        button("Explore a demo account").assertDoesNotExist()
        described("Back").performClick()
        assertOnWelcome()
        compose.onAllNodes(hasText("Sign in") and hasClickAction())[1].performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("Email")).assertIsDisplayed()
        pressBack()
        text(WelcomeContent.CLOSING_TITLE).assertIsDisplayed()
    }

    private fun pressBack() {
        activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun backOnWelcomeLeavesTheApp() {
        start(signedIn = false)
        activity.onActivity { assertFalse("nothing in the app catches Back", it.onBackPressedDispatcher.hasEnabledCallbacks()) }
    }

    @Test
    fun theNavigationBarNeverHidesWhatTheKeyboardIsOnOnWelcome() {
        start(signedIn = false)
        var screen = 0
        activity.onActivity {
            val bars = ViewCompat.getRootWindowInsets(it.window.decorView)!!.getInsets(WindowInsetsCompat.Type.systemBars())
            screen = it.window.decorView.height - bars.bottom
        }
        // Nothing has focus while it goes round to the top.
        val stops = (1..12).mapNotNull {
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
            compose.waitForIdle()
            compose.onAllNodes(isFocused()).fetchSemanticsNodes().singleOrNull()?.also { stop ->
                assertTrue("Tab $it: ${stop.boundsInWindow} in $screen", stop.boundsInWindow.bottom <= screen)
            }?.id
        }
        assertTrue("$stops", stops.toSet().size >= 9)
    }

    @Test
    fun getStartedAndTheCreditsOpenTheirPages() {
        start(signedIn = false)
        repeat(2) {
            compose.onAllNodes(hasText("Get started") and hasClickAction())[it].performScrollTo().performClick()
            compose.onNode(hasText("Create an account") and isHeading()).assertIsDisplayed()
            described("Back").performClick()
        }
        assertEquals(emptyList<String>(), opened)
        listOf("NASA GIBS / EOSDIS", "windy.com", "add new webcam").forEach { button(it).performScrollTo().performClick() }
        assertEquals(listOf("https://www.earthdata.nasa.gov/gibs", "https://www.windy.com/", "https://www.windy.com/webcams/add"), opened)
    }

    @Test
    fun welcomeSaysItsPicturesAndWhatIsInTesting() {
        start(signedIn = false)
        (listOf(WelcomeContent.HERO) + WelcomeContent.FEATURES.mapNotNull { it.shot }).forEach {
            compose.onNodeWithContentDescription(it.alt).performScrollTo().assertIsDisplayed()
        }
        compose.onAllNodesWithText("Email notifications are in testing").assertCountEquals(1)
        compose.onAllNodesWithText("On the website", substring = true).assertCountEquals(0)
        // The webcam drawing says nothing.
        assertEquals(6, compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image)).fetchSemanticsNodes().size)
        (listOf(WelcomeContent.TITLE, WelcomeContent.STEPS_TITLE, WelcomeContent.CLOSING_TITLE) + WelcomeContent.FEATURES.map { it.title })
            .forEach { compose.onNode(hasText(it) and isHeading()).assertExists() }
    }

    @Test
    fun onAPhoneEachWelcomePictureIsUnderItsText() {
        start(signedIn = false)
        val tops = compose.onNode(hasScrollAction()).fetchSemanticsNode().let { page ->
            fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
            // In the order a screen reader goes through them.
            all(page).flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
        }
        val shown = WelcomeContent.FEATURES.filter { it.shot != null }
        assertEquals(5, shown.size)
        shown.forEach { feature ->
            val order = listOf(feature.eyebrow, feature.title, feature.text, feature.shot!!.alt)
            assertEquals(order, tops.filter { it in order })
            val picture = compose.onNodeWithContentDescription(feature.shot.alt).getUnclippedBoundsInRoot()
            val words = compose.onNode(hasText(feature.text)).getUnclippedBoundsInRoot()
            assertTrue(feature.title, picture.top >= words.bottom + 20.dp)
        }
    }

    @Test
    fun thePicturesAreInTheApp() {
        val packed = application.assets.list("shots")!!.toSet()
        assertEquals((listOf(WelcomeContent.HERO) + WelcomeContent.FEATURES.mapNotNull { it.shot }).map { it.file }.toSet(), packed)
        start(signedIn = false)
        packed.forEach { file ->
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            application.assets.open("shots/$file").use { BitmapFactory.decodeStream(it, null, size) }
            assertTrue(file, size.outWidth >= 1280)
        }
    }

    @Test
    fun aSessionThatEndsGoesStraightToSignIn() {
        start()
        backend.account.onCities = { Loaded.SessionEnded }
        described("Refresh").performClick()
        text("Please sign in again.").assertIsDisplayed()
        described("Back").performClick()
        assertOnWelcome()
        // The message was for that one time.
        compose.onAllNodes(hasText("Sign in") and hasClickAction())[0].performClick()
        text("Please sign in again.").assertDoesNotExist()
    }

    // --- Sign in ---

    @Test
    fun signInShowsErrorsAndFreesTheButton() {
        startAtSignIn()
        val reply = CompletableDeferred<SignInResult>()
        backend.onSignIn = { reply.await() }
        button("Sign in").performClick()
        text("Enter your email and password.").assertIsDisplayed()
        assertEquals(0, backend.signInRequests)

        compose.onNode(hasSetTextAction() and hasText("Email")).performTextInput("person@example.com")
        compose.onNode(hasSetTextAction() and hasText("Password")).performTextInput("made-up")
        button("Sign in").performScrollTo().performClick()
        text("Signing in…").assertIsNotEnabled()
        reply.complete(SignInResult.WrongDetails)
        compose.waitForIdle()
        text("Email or password is incorrect.").assertIsDisplayed()
        button("Sign in").assertIsEnabled()
        text("person@example.com").assertExists()
        assertEquals("", passwordField())
    }

    @Test
    fun createAccountAndForgotPasswordOpenTheirForms() {
        startAtSignIn()
        compose.onNode(hasSetTextAction() and hasText("Email")).performTextInput("test@example.com")
        button("Create account").performScrollTo().performClick()
        compose.onNode(hasText("Create an account") and isHeading()).assertIsDisplayed()
        button("Sign in").performScrollTo().performClick()
        button("Forgot password?").performScrollTo().performClick()
        compose.onNode(hasText("Forgot password") and isHeading()).assertIsDisplayed()
        // The typed address comes along.
        text("test@example.com").assertExists()
        button("Back to sign in").performScrollTo().performClick()
        text("test@example.com").assertExists()
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun aboutShowsTheCreditsAndItsLinksOpen() {
        start(signedIn = false)
        button("About").performScrollTo().performClick()
        text("Weather data from Open-Meteo and MET Norway. Weather Insights records past readings; it doesn't forecast.").assertIsDisplayed()
        text("Air quality from Open-Meteo (CC BY 4.0), using Copernicus Atmosphere Monitoring Service data.").assertExists()
        text("Sea temperature from Open-Meteo Marine (CC BY 4.0), generated using E.U. Copernicus Marine Service information.").assertExists()
        text("City search from Open-Meteo, using GeoNames data (CC BY 4.0).").assertExists()
        text("Average is calculated by this app.").assertExists()
        text("Imagery: NASA GIBS / EOSDIS.").assertExists()
        text("Webcams provided by windy.com - add new webcam.").assertExists()
        listOf("Open-Meteo", "MET Norway", "Copernicus Atmosphere Monitoring Service", "E.U. Copernicus Marine Service", "GeoNames", "CC BY 4.0", "NASA GIBS / EOSDIS", "windy.com", "add new webcam", "Source code on GitHub").forEach { button(it).performScrollTo().performClick() }
        assertEquals(
            listOf(
                "https://open-meteo.com/", "https://api.met.no/", "https://atmosphere.copernicus.eu/", "https://marine.copernicus.eu/",
                "https://www.geonames.org/", "https://creativecommons.org/licenses/by/4.0/",
                "https://www.earthdata.nasa.gov/gibs", "https://www.windy.com/", "https://www.windy.com/webcams/add", "https://github.com/treefinderer/weather",
            ),
            opened,
        )
        described("Back").performClick()
        text(WelcomeContent.CLOSING_TITLE).assertIsDisplayed()
    }

    @Test
    fun demoFailsThenOpensAndExits() {
        start(signedIn = false)
        val works = backend.demo.onCities
        backend.demo.onCities = { Loaded.Failed }
        button("Explore a demo account").performScrollTo().performClick()
        text("The demo isn't available right now. Please try again later.").assertExists()
        backend.demo.onCities = works
        button("Explore a demo account").performScrollTo().performClick()
        text("You're exploring a demo account. It's read-only.").assertIsDisplayed()
        openOslo()
        text("You're exploring a demo account. It's read-only.").assertIsDisplayed()
        described("More options").performClick()
        text("Sign out").assertDoesNotExist()
        compose.onAllNodesWithText("Exit demo")[1].performClick()
        assertOnWelcome()
        assertEquals(0, backend.account.citiesRequests)
    }

    // --- Your cities ---

    @Test
    fun citiesLoadFailAndRecover() {
        val reply = CompletableDeferred<Loaded<CityList>>()
        val works = backend.account.onCities
        backend.account.onCities = { reply.await() }
        start()
        text("Loading your cities…").assertIsDisplayed()
        reply.complete(Loaded.Failed)
        text("Can't load your cities. Check your connection and try again.").assertIsDisplayed()
        backend.account.onCities = works
        button("Try again").performClick()
        text("Average of Open-Meteo and MET Norway · Day (12pm), Dec 29").assertIsDisplayed()
        text("No readings yet. First reading at 12am/12pm local time.").assertExists()

        // A failed refresh keeps the list.
        backend.account.onCities = { Loaded.Failed }
        described("Refresh").performClick()
        text("Can't load your cities. Check your connection and try again.").assertIsDisplayed()
        compose.onNode(hasText("Oslo, Oslo, Norway") and hasClickAction()).assertExists()
    }

    @Test
    fun noCitiesOffersTheSearch() {
        backend.account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, emptyList())) }
        start()
        text("No cities yet. Search for a city to add it.").assertIsDisplayed()
        button("Search for a city").performClick()
        compose.onNode(hasSetTextAction() and hasText("Search for a city")).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun aStoredSessionSkipsWelcomeAndSignOutReturnsToIt() {
        start()
        text(WelcomeContent.TITLE).assertDoesNotExist()
        text("Your cities").assertIsDisplayed()
        described("More options").performClick()
        button("Sign out").performClick()
        assertOnWelcome()
        assertEquals(1, backend.signOutRequests)
    }

    @Test
    fun aCardShowsItsExtrasAndDetails() {
        start()
        text("Air quality:  32 · Fair").assertExists()
        listOf("UV 2 · Low", "Sunshine yesterday: 3.4 h", "Air quality: not recorded yet").forEach { text(it).assertExists() }
        // From another time than the card's own.
        text("Sea: 8°C  Night (12am), Dec 29").assertExists()
        described("PM2.5").assertDoesNotExist()
        // Without readings or a picture.
        described("Show details, Lisbon").performScrollTo().performClick()
        described("Remove, Lisbon").assertExists()
        text("No satellite picture yet").assertExists()
        text("No webcam nearby").assertExists()
        val details = described("details, Oslo").performScrollTo()
        assertEquals("Collapsed", details.state())
        details.performClick()
        assertEquals("Expanded", described("Hide details, Oslo").state())
        described("PM2.5. 8.4 µg/m³").performScrollTo().assertIsDisplayed()
        assertTrue(compose.onAllNodes(hasContentDescription("Humidity. Open-Meteo", substring = true)).fetchSemanticsNodes().size == 2)

        // Kept over a rotation and a visit to History, and its own button: the card still opens History.
        activity.recreate()
        described("PM2.5. 8.4 µg/m³").assertExists()
        openOslo()
        text("Daily readings").assertExists()
        described("Back").performClick()
        described("PM2.5. 8.4 µg/m³").assertExists()
        described("Hide details, Oslo").performScrollTo().performClick()
        described("PM2.5").assertDoesNotExist()
    }

    // --- History ---

    @Test
    fun theFirstTimeOnlyTemperatureIsOpenAndTheOthersShowTheirNumbers() {
        start()
        openOslo()
        // Averages are only for periods over 31 days.
        val shown = SectionId.entries.filter { it != SectionId.AVERAGES }.map { it.title }
        shown.forEach { row(it).assertExists() }
        row("Weekly averages").assertDoesNotExist()
        assertEquals(listOf("Day and night temperature"), shown.filter { row(it).state() == "Expanded" })
        listOf("Sun and air", "Temperature", "Rain, wind and sea").forEach { compose.onNode(hasText(it) and isHeading()).assertExists() }
        assertTrue(row("Daylight").spoken().matches(Regex("Daylight\\. \\dh \\d\\dm\\. Dec 29, .+ since Dec 28")))
        assertTrue(row("Sunshine").spoken().matches(Regex("Sunshine\\. [\\d.]+ h\\. Sunshine total, \\d+ of 29 days recorded")))
        assertTrue(row("Air quality").spoken().matches(Regex("Air quality\\. \\d+ [A-Z][a-z ]+\\. Peak, [A-Z][a-z]+ \\d+, (Day|Night) \\(12.m\\)")))
    }

    private fun SemanticsNodeInteraction.spoken() = fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()

    @Test
    fun everySectionOpensItsChart() {
        start()
        openOslo()
        val charts = mapOf(
            "Daylight" to "Daylight: shortest", "Sunshine" to "Sunshine, Nov 30 to Dec 29. Total", "Air quality" to "European AQI, Nov 30",
            "UV and pollen" to "UV and pollen, Nov 30", "Rain and snow" to "Rain and snow, Nov 30", "Wind" to "Wind, Nov 30",
            "Humidity" to "Humidity, Nov 30", "Sea temperature" to "Sea temperature, Nov 30",
        )
        charts.forEach { (name, summary) ->
            compose.onNodeWithContentDescription(summary, substring = true).assertDoesNotExist()
            row(name).performScrollTo().performClick()
            assertEquals("Expanded", row(name).state())
            described(summary).performScrollTo().assertIsDisplayed()
        }
        // All of them over a year, on a real canvas.
        choosePeriod("Last 12 months")
        (charts.values.map { it.replace("Nov 30", "Dec 30") } + "Day and night temperature, Dec 30").forEach { described(it).performScrollTo().assertIsDisplayed() }
        row("Wind").performScrollTo().performClick()
        described("Wind, Dec 30").assertDoesNotExist()
    }

    @Test
    fun openSectionsAreRememberedForTheNextCityAndStart() {
        start()
        openOslo()
        row("Air quality").performScrollTo().performClick()
        described("Back").performClick()
        compose.onNode(hasText("Lisbon, Portugal") and hasClickAction()).performScrollTo().performClick()
        assertEquals("Expanded", row("Air quality").state())
        assertEquals("Collapsed", row("Sunshine").state())
        activity.close()
        activity = ActivityScenario.launch(MainActivity::class.java)
        openOslo()
        assertEquals("Expanded", row("Air quality").state())
    }

    @Test
    fun aChartInItsSectionPicksADate() {
        start()
        openOslo()
        row("Air quality").performScrollTo().performClick()
        described("European AQI, ").performScrollTo().performTouchInput { click(centerRight.copy(x = right - 8)) }
        val picked = compose.onNode(hasContentDescription("Dec 29. Day (12pm) ", substring = true) and SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).spoken()
        assertTrue(picked, picked.matches(Regex("Dec 29\\. Day \\(12pm\\) \\d+ [A-Z].*\\. Night \\(12am\\) \\d+ [A-Z].*")))
        // The temperature chart keeps its own.
        chartSays(Moment(newest, Slot.DAY))
    }

    @Test
    fun jumpToOpensASectionUnderTheBar() {
        start()
        openOslo()
        described("Jump to").assertDoesNotExist()
        button("Jump to").performClick()
        listOf("Period and source", "Daylight", "Sunshine", "Air quality", "Humidity", "Sea temperature", "Daily readings").forEach {
            sheetRow(it).assertExists()
        }
        sheetRow("Humidity").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
        assertEquals("Expanded", row("Humidity").assertIsDisplayed().assertIsFocused().state())
        val gap = row("Humidity").getUnclippedBoundsInRoot().top - compose.onNode(hasScrollAction()).getUnclippedBoundsInRoot().top
        assertTrue("$gap under the bar", gap > 6.dp && gap < 10.dp)

        button("Jump to").performClick()
        sheetRow("Daily readings").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        text("Daily readings").assertIsDisplayed()
        button("Jump to").performClick()
        sheetRow("Period and source").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        compose.onNode(hasText("Period") and hasClickAction()).assertIsDisplayed()
    }

    /** TalkBack follows its own focus, not the keyboard's. What TalkBack itself does when a window closes needs a check by hand. */
    @Test
    fun aJumpAndANewPageMoveTheScreenReader() = withTouchExploration {
        start()
        openOslo()
        val places = listOf(
            "Air quality" to row("Air quality"), "Daily readings" to text("Daily readings"),
            "Period and source" to compose.onNode(hasText("Period") and hasClickAction()), "Humidity" to row("Humidity"),
        )
        places.forEach { (name, element) ->
            button("Jump to").performClick()
            sheetRow(name).performScrollTo().performClick()
            assertReaderOn(name, element)
        }
        choosePeriod("Last 90 days")
        listOf("Older", "Newer").forEach {
            button(it).performScrollTo().performClick()
            assertReaderOn("Daily readings after $it", text("Daily readings"))
            // Away again, so the next one has to move it.
            button("Jump to").performClick()
            sheetRow("Daylight").performScrollTo().performClick()
            assertReaderOn("Daylight", row("Daylight"))
        }
    }

    private fun withTouchExploration(body: () -> Unit) {
        val automation = instrumentation.uiAutomation
        val before = automation.serviceInfo.flags
        fun touchExploration(on: Boolean) {
            automation.serviceInfo = automation.serviceInfo.apply { flags = if (on) before or AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE else before }
            val manager = application.getSystemService(AccessibilityManager::class.java)
            compose.waitUntil(5_000) { manager.isTouchExplorationEnabled == on }
        }
        touchExploration(true)
        try {
            body()
        } finally {
            touchExploration(false)
        }
    }

    /** Asks the screen itself: Compose tells Android about the reader's focus only when a real screen reader is on. */
    private fun assertReaderOn(name: String, element: SemanticsNodeInteraction) {
        fun isOn(): Boolean {
            val id = element.fetchSemanticsNode().id
            var on = false
            onReadersView { on = createAccessibilityNodeInfo(id)?.isAccessibilityFocused == true }
            return on
        }
        compose.waitUntil("the reader is on $name", 5_000) { isOn() }
        element.assertIsDisplayed()
    }

    /** The app's screen as a screen reader has it. */
    private fun onReadersView(body: AccessibilityNodeProvider.() -> Unit) {
        fun composeView(view: View): View? =
            if (view is RootForTest) view else (view as? ViewGroup)?.children?.firstNotNullOfOrNull(::composeView)
        activity.onActivity { composeView(it.window.decorView)!!.accessibilityNodeProvider.body() }
    }

    @Test
    fun turningThePhoneKeepsTheSectionAtTheTop() {
        start()
        openOslo()
        jumpPast("Air quality")
        val upright = gapTo("Air quality")
        turn(landscape = true)
        assertEquals(upright, gapTo("Air quality"), 2f)
        turn(landscape = false)
        assertEquals(upright, gapTo("Air quality"), 2f)
    }

    /** A place kept by an earlier turn must not come back after the page has moved on. */
    @Test
    fun backFromAboutKeepsThePlaceAfterATurn() {
        start()
        openOslo()
        jumpPast("Air quality")
        turn(landscape = true)
        turn(landscape = false)
        assertAboutKeeps("Humidity")

        // Turned while About is open, it is still the latest place.
        val before = gapTo("Humidity")
        visitAbout { turn(landscape = true) }
        assertEquals(before, gapTo("Humidity"), 2f)
        turn(landscape = false)

        // The start of the page is a place too.
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -100_000f) }
        visitAbout()
        assertEquals(0f, compose.onNode(hasScrollAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value(), 0f)
    }

    /** The same for one kept by a visit to another app. */
    @Test
    fun backFromAboutKeepsThePlaceAfterAnotherApp() {
        start()
        openOslo()
        jumpPast("Air quality")
        activity.moveToState(Lifecycle.State.CREATED)
        activity.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        assertAboutKeeps("Humidity")
    }

    private fun assertAboutKeeps(name: String) {
        jumpPast(name)
        val before = gapTo(name)
        visitAbout()
        assertEquals(before, gapTo(name), 2f)
    }

    private fun visitAbout(there: () -> Unit = {}) {
        described("More options").performClick()
        button("About").performClick()
        text("Average is calculated by this app.").assertExists()
        there()
        described("Back").performClick()
        compose.waitForIdle()
    }

    /** Jumps to the section, then scrolls a little on. */
    private fun jumpPast(name: String) {
        button("Jump to").performClick()
        sheetRow(name).performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        compose.waitForIdle()
        assertEquals(8f, gapTo(name), 2f)
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100f) }
        compose.waitForIdle()
    }

    /** From the bar to the section's header, in dp. */
    private fun gapTo(name: String) =
        (row(name).getUnclippedBoundsInRoot().top - compose.onNode(hasScrollAction()).getUnclippedBoundsInRoot().top).value

    private fun turn(landscape: Boolean) {
        val (asked, expected) =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE to Configuration.ORIENTATION_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT to Configuration.ORIENTATION_PORTRAIT
        activity.onActivity { it.requestedOrientation = asked }
        compose.waitUntil(10_000) {
            var turned = false
            activity.onActivity { turned = it.resources.configuration.orientation == expected }
            turned
        }
        compose.waitForIdle()
    }

    private fun sheetRow(name: String) =
        compose.onNode(hasContentDescription(name, substring = true) and hasClickAction() and hasAnyAncestor(isDialog()))

    @Test
    fun oneFailedPartLeavesTheOthersAndRefreshReadsItAgain() {
        val works = backend.account.onWeather
        backend.account.onWeather = { flowOf(Samples.weather(it.from, it.to).copy(sunshine = Part.Failed)) }
        start()
        openOslo()
        assertEquals("Sunshine. Sunshine couldn't be loaded", row("Sunshine").spoken())
        row("Sunshine").performScrollTo().performClick()
        text("Sunshine couldn't be loaded.").assertIsDisplayed()
        assertTrue(row("Air quality").spoken().contains("Peak"))
        text("Daily readings").assertExists()
        backend.account.onWeather = works
        described("Refresh").performClick()
        described("Sunshine, Nov 30").assertExists()
    }

    @Test
    fun anInlandCityHasNoSeaAndALateAirRowSaysSo() {
        val air = CompletableDeferred<Unit>()
        backend.account.onWeather = { request ->
            flow {
                val all = Samples.weather(request.from, request.to).copy(sea = Part.Ready(emptyList()))
                emit(all.copy(air = Part.Loading))
                air.await()
                emit(all)
            }
        }
        start()
        openOslo()
        row("Sea temperature").assertDoesNotExist()
        assertEquals("Air quality. Loading…", row("Air quality").spoken())
        described("AQI. Day").assertDoesNotExist()
        air.complete(Unit)
        compose.waitForIdle()
        assertTrue(row("Air quality").spoken().contains("Peak"))
        described("AQI. Day").assertExists()
    }

    @Test
    fun aDateWithOnlyAnAirRowOpens() {
        backend.account.onHistory = { Loaded.Success(Samples.readings(today, today)) }
        val air = AirReading(Slot.DAY, today.minusDays(2), 42.0, 8.4, null, null, null, null)
        backend.account.onWeather = { flowOf(Weather(air = Part.Ready(AirPeriod(listOf(air))))) }
        start()
        openOslo()
        tableRow(today.minusDays(2)).performScrollTo().performClick()
        described("AQI. Day 42 Moderate. Night no reading").performScrollTo().assertIsDisplayed()
        described("PM2.5. Day 8.4 µg/m³. Night no reading").assertExists()
        assertFalse(SemanticsActions.OnClick in tableRow(today.minusDays(1)).fetchSemanticsNode().config)
    }

    @Test
    fun historyLoadsFailsAndRecovers() {
        val works = backend.account.onHistory
        backend.account.onHistory = { Loaded.Failed }
        start()
        openOslo()
        text("Couldn't load the history. Check your connection and try again.").assertIsDisplayed()
        val weather = backend.account.onWeather
        backend.account.onHistory = { Loaded.Success(emptyList()) }
        backend.account.onWeather = { flowOf(Weather(air = Part.Ready(AirPeriod(emptyList())), pictures = Part.Ready(Pictures(emptyList())))) }
        button("Try again").performClick()
        text("No readings in this period. Readings are recorded at 12am and 12pm local time.").assertIsDisplayed()
        backend.account.onHistory = works
        backend.account.onWeather = weather
        described("Refresh").performClick()
        text("Daily readings").assertExists()
        backend.account.onHistory = { Loaded.Gone }
        described("Refresh").performClick()
        text("This city is no longer in your list.").assertIsDisplayed()
    }

    @Test
    fun aLateReplyDoesNotReplaceThePeriodChosenAfterIt() {
        start()
        openOslo()
        val slow = CompletableDeferred<Unit>()
        backend.account.onHistory = { request ->
            if (request.from == today.minusDays(89)) slow.await()
            Loaded.Success(Samples.readings(request.from, request.to))
        }
        choosePeriod("Last 90 days")
        text("Loading history…").assertIsDisplayed()
        choosePeriod("Last 7 days")
        slow.complete(Unit)
        compose.waitForIdle()
        text("Days 1–7 of 7").assertExists()
    }

    private fun choosePeriod(label: String) {
        compose.onNode(hasText("Period") and hasClickAction()).performScrollTo().performClick()
        button(label).performClick()
    }

    @Test
    fun pagesTurnAndANewSourceGoesBackToTheFirst() {
        start()
        openOslo()
        choosePeriod("Last 90 days")
        button("Newer").performScrollTo().assertIsNotEnabled()
        button("Older").performClick()
        text("Days 32–62 of 90").assertExists()
        text("Daily readings").assertIsDisplayed()
        button("MET Norway").performScrollTo().performClick()
        button("MET Norway").assertIsSelected()
        text("Days 1–31 of 90").assertExists()
    }

    @Test
    fun aRowOpensAndSaysItsFields() {
        start()
        openOslo()
        // The newest date starts open.
        described("Precipitation. Day 0.4 mm. Night 0.4 mm").performScrollTo().assertIsDisplayed()
        val row = tableRow(today.minusDays(1)).performScrollTo()
        assertEquals("Collapsed", row.state())
        row.performClick()
        assertEquals("Expanded, Selected", row.state())
        // Dates without readings don't open and don't say a dash.
        val empty = described("Dec 11. Day (12pm) no reading. Night (12am) no reading").performScrollTo()
        assertFalse(SemanticsActions.OnClick in empty.fetchSemanticsNode().config)
    }

    private fun SemanticsNodeInteraction.state() = fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    @Test
    fun theChartSpeaksItsSummaryAndPicksDates() {
        start()
        openOslo()
        val summary = "Day and night temperature, Nov 30 to Dec 29, Average. Day -2°C to 6°C, night -8°C to 0°C."
        val description = chart().performScrollTo().fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
        assertEquals(listOf(summary), description)
        // It opens on the newest picture.
        chartSays(Moment(newest, Slot.DAY))

        // A tap picks the nearest point. A second one clears nothing.
        repeat(2) {
            tapNewest(Slot.DAY)
            chartSays(Moment(today, Slot.DAY))
        }
        tapNewest(Slot.NIGHT)
        chartSays(Moment(today, Slot.NIGHT))

        // A screen reader's actions.
        fun act(name: String) {
            val action = chart().fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == name }
            compose.runOnIdle { action.action() }
            compose.waitForIdle()
        }
        act("Older")
        chartSays(Moment(today.minusDays(1), Slot.DAY))
        act("Newer")
        chartSays(Moment(today, Slot.NIGHT))

        // A keyboard.
        chart().performSemanticsAction(SemanticsActions.RequestFocus)
        chart().performKeyInput { pressKey(Key.DirectionRight) }
        chartSays(Moment(today, Slot.DAY))
        chart().performKeyInput { pressKey(Key.DirectionRight) }
        chartSays(Moment(today, Slot.DAY))
        chart().performKeyInput { pressKey(Key.MoveHome) }
        chartSays(Moment(today.minusDays(29), Slot.NIGHT))
        chart().performKeyInput { pressKey(Key.Escape) }
        chartSays(Moment(today.minusDays(29), Slot.NIGHT))
    }

    /** Near today's 1°C by day, or -5°C by night, on an axis from 10°C to -10°C. */
    private fun tapNewest(slot: Slot) = chart().performTouchInput { click(Offset(right - 12.dp.toPx(), height * if (slot == Slot.DAY) 0.44f else 0.7f)) }

    /** The samples' newest finished day, which has pictures. */
    private val newest = today.minusDays(2)

    /** The readout has the point first, and then the date's values in the same words as its table row. */
    private fun chartSays(point: Moment) {
        val values = readout(point.date).substringAfter(". ")
        compose.onNodeWithContentDescription("${point.label}. $values").assertExists()
    }

    // --- Satellite pictures and the live view (spec 0029, phase 5) ---

    private fun viewerSays(point: Moment) = compose.onNode(hasText(point.label) and hasAnyAncestor(hasScrollAction())).assertExists()
    private fun pictureOf(date: LocalDate, slot: Slot) = PictureText.description(Samples.picture(Samples.oslo, date, slot), "Oslo")
    private fun picture(date: LocalDate, slot: Slot) = compose.onNodeWithContentDescription(pictureOf(date, slot))
    private fun openViewer() {
        start()
        openOslo()
        row("Satellite pictures").performScrollTo().performClick()
        compose.waitForIdle()
    }

    /** Waits for a picture that was loaded outside Compose. */
    private fun waitForMarker(count: Int = 1) = compose.waitUntil(5_000) { backend.pictures.files.size >= count }

    @Test
    fun aCardShowsItsPictureInItsDetailsAndSaysWhenItFails() {
        backend.pictures.onFile = { false }
        start()
        described("Show details, Oslo").performScrollTo().performClick()
        val name = pictureOf(today.minusDays(1), Slot.DAY)
        text("Picture unavailable").performScrollTo()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Picture unavailable").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription(name).assertDoesNotExist()
        text("True color · Day (12pm), Dec 28 · Imagery: NASA GIBS / EOSDIS").assertDoesNotExist()
        val tried = backend.pictures.files.size
        // The same address isn't tried again. A new one is, and works.
        described("Refresh").performClick()
        compose.waitForIdle()
        assertEquals(tried, backend.pictures.files.size)
        backend.pictures.onFile = { true }
        backend.account.onCardWeather = { city -> Samples.cardWeather(city).let { it.copy(picture = Part.Ready(Samples.picture(city, today.minusDays(1), Slot.DAY).copy(address = "https://pictures.example/new/day.jpg"))) } }
        described("Refresh").performClick()
        compose.waitUntil(5_000) { "https://pictures.example/new/day.jpg" in backend.pictures.files }
        compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription(name)).fetchSemanticsNodes().isNotEmpty() }
        text("True color · Day (12pm), Dec 28 · Imagery: NASA GIBS / EOSDIS").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aNewAddressLoadsNoPictureAgain() {
        start()
        described("Show details, Oslo").performScrollTo().performClick()
        described("Satellite picture of the area around Oslo").performScrollTo()
        waitForMarker()
        compose.waitForIdle()
        val before = backend.pictures.files.toList()
        backend.account.onCardWeather = { city -> Samples.cardWeather(city).let { card -> card.copy(picture = Part.Ready(Samples.picture(city, today.minusDays(1), Slot.DAY).copy(address = "https://pictures.example/again.jpg"))) } }
        described("Refresh").performClick()
        compose.waitForIdle()
        assertEquals(before, backend.pictures.files)
    }

    @Test
    fun theViewerTheChartAndTheTableStayOnOneDate() {
        openViewer()
        assertEquals("Satellite pictures. Day (12pm), Dec 27", row("Satellite pictures").spoken())
        picture(newest, Slot.DAY).assertExists()
        text("True color · Day (12pm), Dec 27 · Imagery: NASA GIBS / EOSDIS").assertExists()
        assertEquals("Collapsed, Selected", tableRow(newest).state())

        // From the viewer.
        described("Older picture").performScrollTo().performClick()
        viewerSays(Moment(newest, Slot.NIGHT))
        picture(newest, Slot.NIGHT).assertExists()
        text("Infrared · Night (12am), Dec 27 · Imagery: NASA GIBS / EOSDIS").assertExists()
        chartSays(Moment(newest, Slot.NIGHT))

        // From the table: the night stays a night.
        val day = today.minusDays(4)
        tableRow(day).performScrollTo().performClick()
        viewerSays(Moment(day, Slot.NIGHT))
        chartSays(Moment(day, Slot.NIGHT))
        assertEquals("Expanded, Selected", tableRow(day).state())
        assertEquals("Collapsed", tableRow(newest).state())

        // From the chart, whose button goes to the picture.
        chart().performScrollTo()
        tapNewest(Slot.DAY)
        viewerSays(Moment(today, Slot.DAY))
        text("The satellite picture for Day (12pm), Dec 29 is saved after midnight, city time.").assertExists()
        button("Satellite pictures").performScrollTo().performClick()
        compose.waitForIdle()
        row("Satellite pictures").assertIsFocused().assertIsDisplayed()
    }

    /** Comparing draws day and night apart. A tap on a night point has to pick the night there too. */
    @Test
    fun aNightPointIsPickedWhileComparing() {
        openViewer()
        compare("Lisbon, Portugal")
        chart().performScrollTo()
        chart().performTouchInput { click(Offset(right - 12.dp.toPx(), height * 0.8f)) }
        compose.waitForIdle()
        val picked = row("Satellite pictures").spoken()
        assertTrue("a tap on the night plot picked $picked", picked.startsWith("Satellite pictures. Night (12am)"))
    }

    /** Each plot, its label, and the space between them. The readout, the ring's step, the picture and the table agree. */
    @Test
    fun aTapWhileComparingStaysInItsOwnPlot() {
        openViewer()
        compare("Lisbon, Portugal")
        fun tap(high: Float, x: Float? = null) {
            chart().performScrollTo().performTouchInput { click(Offset(x ?: (right - 12.dp.toPx()), height * high)) }
            compose.waitForIdle()
        }
        fun picked() = row("Satellite pictures").spoken().removePrefix("Satellite pictures. ")
        for ((high, slot) in listOf(0.2f to Slot.DAY, 0.8f to Slot.NIGHT, 0.44f to Slot.DAY, 0.53f to Slot.NIGHT, 0.99f to Slot.NIGHT, 0f to Slot.DAY)) {
            tap(high)
            // Far from the line, another date's point can be nearer.
            assertTrue("at $high: ${picked()}", picked().startsWith(slot.label))
            described("${picked()}. Oslo").assertExists()
        }
        // Further left, on a date with a picture.
        tap(0.8f)
        compose.waitUntil(5_000) {
            chart().performScrollTo().performTouchInput { click(Offset(width * 0.8f, height * 0.8f)) }
            compose.waitForIdle()
            picked().startsWith("Night")
        }
        val date = picked().substringAfter(", ")
        val at = (0L..29L).map { today.minusDays(it) }.single { Format.day(it) == date }
        viewerSays(Moment(at, Slot.NIGHT))
        described("Night (12am), $date. Oslo").assertExists()
        assertTrue("$at", tableRowState(at).endsWith("Selected"))
    }

    private fun tableRowState(date: LocalDate) = compose.onNode(
        SemanticsMatcher("$date") { node -> node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("${Format.day(date)}. ") } == true },
    ).state().orEmpty()

    @Test
    fun atTheEndsTheFocusGoesToTheOtherButton() {
        openViewer()
        choosePeriod("Last 7 days")
        compose.waitForIdle()
        described("Newer picture").performScrollTo().performSemanticsAction(SemanticsActions.RequestFocus)
        repeat(4) { described("Newer picture").performClick() }
        viewerSays(Moment(today, Slot.DAY))
        described("Newer picture").assertIsNotEnabled()
        compose.waitForIdle()
        described("Older picture").assertIsEnabled().assertIsFocused()
    }

    @Test
    fun aRowShowsItsPictureAndTheWayBackReturnsToIt() {
        start()
        openOslo()
        val day = today.minusDays(4)
        tableRow(day).performScrollTo().performClick()
        described("Show picture, Dec 25").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals("Expanded", row("Satellite pictures").assertIsFocused().state())
        picture(day, Slot.DAY).assertExists()
        button("Back to Daily readings").performClick()
        compose.waitForIdle()
        described("Show picture, Dec 25").assertIsDisplayed().assertIsFocused()
        button("Back to Daily readings").assertDoesNotExist()
        // Today's has none yet.
        described("Show picture, Dec 29").assertDoesNotExist()
    }

    @Test
    fun theWayBackFromAPictureIsNextForAScreenReader() = withTouchExploration {
        start()
        openOslo()
        val day = today.minusDays(4)
        tableRow(day).performScrollTo().performClick()
        described("Show picture, Dec 25").performScrollTo().performClick()
        assertReaderOn("the section", row("Satellite pictures"))
        button("Back to Daily readings").assertIsDisplayed().performClick()
        assertReaderOn("the row's button", described("Show picture, Dec 25"))
    }

    @Test
    fun aDateWithOnlyAPictureIsListedAndOpens() {
        val date = today.minusDays(3)
        backend.account.onHistory = { Loaded.Success(Samples.readings(today, today)) }
        backend.account.onWeather = { flowOf(Weather(air = Part.Ready(AirPeriod(emptyList())), pictures = Part.Ready(Pictures(listOf(Samples.picture(Samples.oslo, date, Slot.NIGHT)))))) }
        openViewer()
        viewerSays(Moment(date, Slot.NIGHT))
        tableRow(date).performScrollTo().performClick()
        described("Show picture, Dec 26").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun signedOutLeavesNoPicture() {
        openViewer()
        waitForMarker()
        val before = backend.pictures.clears
        described("More options").performClick()
        button("Sign out").performClick()
        assertOnWelcome()
        assertEquals(before + 1, backend.pictures.clears)
        described("Satellite picture of").assertDoesNotExist()
    }

    /** What the player shows instead of Windy's page, which no test may ask for. */
    private fun camera(page: String) = Webcam.Found("Oslo › South: Harbour", "https://webcams.example/oslo", "data:text/html,$page")

    /** The plain Android 8.0 emulator has none. There only [aPlayerThatFailsSaysSoAndTheLinksStay] can run. */
    private fun needsWebView() = assumeTrue("this device has no WebView", WebView.getCurrentWebViewPackage() != null)

    private fun startWithCamera(webcam: Webcam) {
        backend.account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, Samples.cities.map { it.copy(city = it.city.copy(webcam = webcam)) })) }
        start()
        listOf("Oslo", "Lisbon").forEach { described("Show details, $it").performScrollTo().performClick() }
    }

    private fun players(): List<WebView> {
        val found = mutableListOf<WebView>()
        fun look(view: View) { if (view is WebView) found += view else (view as? ViewGroup)?.children?.forEach(::look) }
        activity.onActivity { look(it.window.decorView) }
        return found
    }

    private fun liveButton(name: String, index: Int = 0) = compose.onAllNodes(hasContentDescription("$name: ", substring = true) and hasClickAction())[index]

    @Test
    fun aLiveViewOpensOnlyWhenAskedAndOnlyOneAtATime() {
        needsWebView()
        startWithCamera(camera("<p>Made up</p>"))
        assertEquals(0, players().size)
        liveButton("Live view", 0).performScrollTo().performClick()
        compose.waitUntil(20_000) { players().size == 1 && compose.onAllNodes(hasContentDescription("Loading")).fetchSemanticsNodes().isEmpty() }
        text("Picture unavailable").assertDoesNotExist()
        val first = players().single()
        liveButton("Live view", 0).performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(players().single() !== first)

        // Turned, it is open again. After another screen it isn't.
        activity.recreate()
        compose.waitUntil(20_000) { players().size == 1 }
        compose.onNode(hasText("Oslo, Oslo, Norway") and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
        described("Back").performClick()
        compose.waitForIdle()
        assertEquals(0, players().size)
        liveButton("Live view", 0).performScrollTo().performClick()
        liveButton("Hide live view").performClick()
        compose.waitForIdle()
        assertEquals(0, players().size)
        // Hidden details hide it too.
        liveButton("Live view", 0).performScrollTo().performClick()
        described("Hide details, Oslo").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(0, players().size)
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun aPlayerThatFailsSaysSoAndTheLinksStay() {
        // The name can't exist, so nothing is reached.
        startWithCamera(camera("").copy(player = "https://player.invalid/"))
        liveButton("Live view").performScrollTo().performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithText("Picture unavailable").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("a failed one is gone", 0, players().size)
        compose.onAllNodes(hasText("Oslo › South: Harbour") and hasClickAction())[0].performScrollTo().performClick()
        compose.onAllNodes(hasText("windy.com") and hasClickAction())[0].performScrollTo().performClick()
        compose.onAllNodes(hasText("add new webcam") and hasClickAction())[0].performScrollTo().performClick()
        assertEquals(listOf("https://webcams.example/oslo", "https://www.windy.com/", "https://www.windy.com/webcams/add"), opened)
    }

    @Test
    fun thePlayerHasNothingItDoesNotNeed() {
        needsWebView()
        startWithCamera(camera("<p>Made up</p>"))
        liveButton("Live view").performScrollTo().performClick()
        compose.waitUntil(20_000) { players().size == 1 }
        val view = players().single()
        activity.onActivity {
            view.settings.run {
                assertTrue(javaScriptEnabled)
                assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW, mixedContentMode)
                assertEquals(
                    List(5) { false },
                    listOf(allowFileAccess, allowContentAccess, domStorageEnabled, javaScriptCanOpenWindowsAutomatically, supportMultipleWindows()),
                )
            }
            assertFalse(CookieManager.getInstance().acceptThirdPartyCookies(view))
        }
    }

    /** Only the player is ever the page: a script can't change it, and a tapped link opens in the browser. */
    @Test
    fun thePlayerIsTheOnlyPage() {
        needsWebView()
        startWithCamera(camera("<body style='margin:0'><a style='display:block;height:100vh;background:teal' href='https://link.invalid/x'>Made up</a>"))
        liveButton("Live view").performScrollTo().performClick()
        compose.waitUntil(20_000) { compose.onAllNodes(hasContentDescription("Loading")).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription("Live webcam: Oslo › South: Harbour").performScrollTo()
        // A finger on the glass: the page has to see that a person did it. It is drawn a little after it has loaded.
        compose.waitUntil(20_000) {
            val at = IntArray(2)
            val view = players().single()
            activity.onActivity { view.getLocationOnScreen(at) }
            val down = SystemClock.uptimeMillis()
            for ((action, time) in listOf(MotionEvent.ACTION_DOWN to down, MotionEvent.ACTION_UP to down + 60)) {
                instrumentation.sendPointerSync(MotionEvent.obtain(down, time, action, at[0] + view.width / 2f, at[1] + view.height / 2f, 0))
            }
            SystemClock.sleep(300)
            opened.isNotEmpty()
        }
        assertEquals(setOf<String?>("https://link.invalid/x"), opened.toSet())
        assertEquals(1, players().size)
    }

    /** Android doesn't ask before a form is posted. The pages are the test's own: no address here exists or is reached. */
    @Test
    fun aPageThatPostsItselfAwayHasFailed() {
        needsWebView()
        start()
        val started = mutableListOf<String>()
        var ready = 0
        var failed = 0
        lateinit var view: WebView
        fun open(page: String) = activity.onActivity {
            // As stored, but not as a WebView writes it.
            view = playerView(it, "https://PLAYER.invalid", { link -> opened += link }, { ready++ }) { failed++ }
            val real = view.webViewClient
            view.webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                    WebResourceResponse("text/html", "utf-8", (if (request.url.host == "player.invalid") page else "<p>Elsewhere</p>").byteInputStream())
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = real.shouldOverrideUrlLoading(view, request)
                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    started += url
                    real.onPageStarted(view, url, favicon)
                }
                override fun onPageFinished(view: WebView, url: String) = real.onPageFinished(view, url)
                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) = real.onReceivedError(view, request, error)
            }
            // The first request can already be on its way, past the pages above. This one takes its place.
            view.loadUrl("https://PLAYER.invalid")
        }
        open("<p>The player</p>")
        compose.waitUntil(20_000) { ready > 0 && started.isNotEmpty() }
        assertEquals("its own address is no other page", listOf("https://player.invalid/") to 0, started to failed)
        activity.onActivity { view.destroy() }

        started.clear()
        open("<body onload='document.forms[0].submit()'><form method=post target=_top action='https://elsewhere.invalid/x'></form>")
        compose.waitUntil(20_000) { failed > 0 }
        assertEquals(listOf("https://player.invalid/", "https://elsewhere.invalid/x"), started)
        assertEquals(emptyList<String>(), opened)
        activity.onActivity { view.destroy() }

        // Moving about inside its own page is not leaving it: the address changes and the player stays.
        ready = 0
        failed = 0
        open("<p>The player</p><script>onload = () => setTimeout(() => { history.pushState(null, '', '/live?at=1'); location.hash = 'now' }, 100)</script>")
        compose.waitUntil(20_000) {
            var at: String? = null
            activity.onActivity { at = view.url }
            at == "https://player.invalid/live?at=1#now"
        }
        SystemClock.sleep(500)
        instrumentation.waitForIdleSync()
        assertEquals(0, failed)
        assertEquals(emptyList<String>(), opened)
        activity.onActivity { view.destroy() }
    }

    @Test
    fun whatThePlayerSavedGoesOnceItIsClosed() {
        needsWebView()
        startWithCamera(camera("<p>Made up</p>"))
        liveButton("Live view").performScrollTo().performClick()
        compose.waitUntil(20_000) { players().size == 1 }
        val cookies = CookieManager.getInstance()
        cookies.setCookie("https://player.invalid", "a=1")
        assertEquals("a=1", cookies.getCookie("https://player.invalid"))
        PlayerFiles.clear(instrumentation.targetContext)
        compose.waitForIdle()
        assertEquals("not under an open player", "a=1", cookies.getCookie("https://player.invalid"))
        liveButton("Hide live view").performScrollTo().performClick()
        compose.waitUntil(5_000) { cookies.getCookie("https://player.invalid") == null }
    }

    @Test
    fun aPageThatLeavesByItselfHasFailed() {
        needsWebView()
        startWithCamera(camera("<script>location.href='https://elsewhere.invalid/'</script>"))
        liveButton("Live view").performScrollTo().performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithText("Picture unavailable").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun twelveMonthsDrawTheWholeYear() {
        start()
        openOslo()
        choosePeriod("Last 12 months")
        text("Days 1–31 of 365").assertExists()
        // Drawing 365 dates, gaps included, on a real canvas.
        chart().performScrollTo().assertIsDisplayed()
        described("Day and night temperature, Dec 30 to Dec 29, Average.").assertExists()
    }

    /** What the readout and the table's row say for a date. */
    private fun readout(date: LocalDate): String {
        val shown = Samples.readings(date, date).groupBy { it.slot }.mapValues { Format.temperature(it.value.first().temperatureC, TemperatureUnit.C) }
        return "${Format.day(date)}. " + shown.entries.joinToString(". ") { (slot, value) -> "${slot.label} $value" }
    }

    @Test
    fun aNewActivityKeepsTheEmailAndTheScreenButNotThePassword() {
        startAtSignIn()
        compose.onNode(hasSetTextAction() and hasText("Email")).performTextInput("person@example.com")
        compose.onNode(hasSetTextAction() and hasText("Password")).performTextInput("made-up")
        activity.recreate()
        text("person@example.com").assertExists()
        assertEquals("", passwordField())

        described("Back").performClick()
        button("Explore a demo account").performScrollTo().performClick()
        openOslo()
        choosePeriod("Last 90 days")
        button("Older").performScrollTo().performClick()
        activity.recreate()
        text("Days 32–62 of 90").assertExists()
    }

    private fun passwordField() =
        compose.onNode(hasSetTextAction() and hasText("Password")).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    // --- Ranges and comparing (spec 0029, phase 2) ---

    private val far = today.minusDays(40)

    /** Lisbon is 3°C warmer than Oslo, and Oslo's sources are far apart on 12 days, one of them on the table's second page. */
    private fun withGapsAndWarmLisbon() {
        val gaps = (0L..10L).map { today.minusDays(it) }.toSet() + far
        backend.account.onHistory = { request ->
            val rows = Samples.readings(request.from, request.to)
            Loaded.Success(if (request.cityId == Samples.lisbon.id) rows.map { it.copy(temperatureC = it.temperatureC!! + 3) } else Samples.withGaps(rows, gaps))
        }
    }

    private fun compare(city: String) {
        compose.onNode(hasText("Compare with") and hasClickAction()).performScrollTo().performClick()
        button(city).performClick()
        compose.waitForIdle()
    }

    private fun gapButton(date: LocalDate) = compose.onNode(hasContentDescription("${Format.day(date)}, 5.0°C") and hasClickAction())
    /** The chart's readout says the same, but with its slot first. */
    private fun tableRow(date: LocalDate) = compose.onNode(
        SemanticsMatcher("the row of $date") { node -> node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("${Format.day(date)}. Day (12pm)") } == true },
    )
    private fun scrolled() = compose.onNode(hasScrollAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    @Test
    fun aCustomRangeIsPickedCheckedAndApplied() {
        start()
        openOslo()
        text("Custom range (local dates)").assertDoesNotExist()
        choosePeriod("Custom range")
        compose.onNodeWithContentDescription("From, Nov 30, 2026").performScrollTo().performClick()
        pickDate(LocalDate.of(2026, 12, 29))
        compose.onNodeWithContentDescription("To, Dec 29, 2026").performClick()
        pickDate(LocalDate.of(2026, 12, 28))
        button("Apply").performScrollTo().performClick()
        text("The start date must be on or before the end date.").assertIsDisplayed()
        text("Days 1–30 of 30").assertExists()
        compose.onNodeWithContentDescription("From, Dec 29, 2026").performScrollTo().performClick()
        pickDate(LocalDate.of(2025, 11, 1))
        button("Apply").performClick()
        text("Choose a range of at most 366 days.").assertIsDisplayed()
        compose.onNodeWithContentDescription("From, Nov 1, 2025").performScrollTo().performClick()
        pickDate(LocalDate.of(2026, 11, 20))
        button("Apply").performClick()
        text("Choose a range of at most 366 days.").assertDoesNotExist()
        text("Days 1–31 of 39").assertExists()
        text("Custom range").assertExists()
        row("Weekly averages").performScrollTo().performClick()
        described("Weekly average temperature, Nov 20 to Dec 28, Average.").performScrollTo().assertIsDisplayed()

        activity.recreate()
        compose.onNodeWithContentDescription("From, Nov 20, 2026").assertExists()
        text("Days 1–31 of 39").assertExists()
        choosePeriod("Last 7 days")
        text("Custom range (local dates)").assertDoesNotExist()
        text("Days 1–7 of 7").assertExists()
    }

    /** Sets the system's date picker, which allows nothing after today in the city, and closes it. */
    private fun pickDate(date: LocalDate) {
        compose.waitForIdle()
        onView(isAssignableFrom(DatePicker::class.java)).inRoot(RootMatchers.isDialog()).perform(object : ViewAction {
            override fun getConstraints() = isAssignableFrom(DatePicker::class.java)
            override fun getDescription() = "pick $date"
            override fun perform(controller: UiController, view: View) {
                val picker = view as DatePicker
                assertEquals(today, Instant.ofEpochMilli(picker.maxDate).atZone(ZoneId.systemDefault()).toLocalDate())
                picker.updateDate(date.year, date.monthValue - 1, date.dayOfMonth)
                controller.loopMainThreadUntilIdle()
            }
        })
        onView(withId(android.R.id.button1)).inRoot(RootMatchers.isDialog()).perform(ViewActions.click())
        // The dialog ran on the real clock. On the test's own, the next click on the same field would come too soon to count.
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    @Test
    fun comparingAddsTheSecondCityEverywhereAndNoneRemovesIt() {
        withGapsAndWarmLisbon()
        start()
        openOslo()
        compare("Lisbon, Portugal")
        described("Difference, Lisbon ").performScrollTo().assertIsDisplayed()
        assertTrue(row("Sunshine").spoken().matches(Regex("Sunshine\\. .* h\\. Sunshine total, .* recorded\\. Lisbon [\\d.]+ h, \\d+ of 29 days")))
        assertTrue(row("Rain and snow").spoken().contains(". Lisbon "))
        assertFalse(row("Wind").spoken().contains("Lisbon"))
        text("Compare with").assertExists()
        val others = listOf("Daylight", "Sunshine", "Air quality", "UV and pollen", "Rain and snow", "Wind", "Humidity")
        others.forEach { row(it).performScrollTo().performClick() }
        val charts = listOf("Daylight: ", "Sunshine, ", "European AQI, ", "UV and pollen, ", "Day and night temperature, ", "Rain and snow, ", "Wind, ", "Humidity, ")
        fun chartOf(name: String) = compose.onNode(hasContentDescription(name, substring = true) and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
        charts.forEach { assertTrue(it, chartOf(it).performScrollTo().assertIsDisplayed().spoken().contains("Lisbon: ")) }
        // The readout names each city, on a real canvas with both.
        chart().performScrollTo().performSemanticsAction(SemanticsActions.RequestFocus)
        chart().performKeyInput { pressKey(Key.MoveEnd) }
        described("Day (12pm), Dec 29. Oslo · Day (12pm) ").assertExists()
        choosePeriod("Last 12 months")
        charts.forEach { chartOf(it).performScrollTo().assertIsDisplayed() }

        compare("None")
        described("Difference").assertDoesNotExist()
        assertFalse(row("Sunshine").spoken().contains("Lisbon"))
    }

    @Test
    fun theDemoEndsAComparisonWithACityItDoesNotHave() {
        backend.demo.onHistory = { if (it.cityId == Samples.lisbon.id) Loaded.Gone else Loaded.Success(Samples.readings(it.from, it.to)) }
        start(signedIn = false)
        button("Explore a demo account").performScrollTo().performClick()
        openOslo()
        compare("Lisbon, Portugal")
        text("Couldn't load Lisbon's readings.").performScrollTo().assertIsDisplayed()
        text("None").assertExists()
        described("Difference").assertDoesNotExist()
        text("Daily readings").assertExists()
    }

    /** Spec 0029, criterion 6, as a demo visitor meets it, with the account in °F. */
    @Test
    fun theDemoRunsACustomRangeAComparisonAndALargeGapDay() {
        withGapsAndWarmLisbon()
        backend.demo.onHistory = backend.account.onHistory
        backend.demo.onCities = { Loaded.Success(CityList(TemperatureUnit.F, Samples.cities)) }
        start(signedIn = false)
        button("Explore a demo account").performScrollTo().performClick()
        openOslo()
        choosePeriod("Custom range")
        compose.onNodeWithContentDescription("From, Nov 30, 2026").performScrollTo().performClick()
        pickDate(LocalDate.of(2026, 10, 1))
        button("Apply").performScrollTo().performClick()
        text("Days 1–31 of 90").assertExists()
        compare("Lisbon, Portugal")
        described("Difference, Lisbon 5.1°F warmer").performScrollTo().assertIsDisplayed()
        row("Source agreement").performScrollTo().performClick()
        button("Show all 12").performScrollTo().performClick()
        compose.onNode(hasContentDescription("${Format.day(far)}, 9.0°F") and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
        text("Days 32–62 of 90").assertExists()
        assertEquals("Expanded", tableRow(far).assertIsDisplayed().assertIsFocused().state())
        button("Back to Source agreement").performClick()
        compose.waitForIdle()
        compose.onNode(hasContentDescription("${Format.day(far)}, 9.0°F") and hasClickAction()).assertIsDisplayed().assertIsFocused()
        assertTrue(backend.account.historyRequests.isEmpty())
    }

    @Test
    fun oneCityHasNothingToCompareWith() {
        backend.account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, Samples.cities.take(1))) }
        start()
        openOslo()
        text("Compare with").assertDoesNotExist()
    }

    private fun openAgreement() {
        withGapsAndWarmLisbon()
        start()
        openOslo()
        choosePeriod("Last 90 days")
        row("Source agreement").performScrollTo().performClick()
        text("Days over 3°C").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aLargeGapDayOpensItsRowOnAnotherPageAndBackReturns() {
        openAgreement()
        gapButton(far).assertDoesNotExist()
        button("Show all 12").performScrollTo().performClick()
        button("Show all 12").assertDoesNotExist()
        compose.waitForIdle()
        // The day that took the button's place.
        gapButton(today.minusDays(10)).assertIsFocused()
        gapButton(far).performScrollTo()
        listOf<() -> Unit>({ button("Back to Source agreement").performClick() }, ::pressBack).forEach { goBack ->
            val before = scrolled()
            gapButton(far).performClick()
            compose.waitForIdle()
            text("Days 32–62 of 90").assertExists()
            assertEquals("Expanded", tableRow(far).assertIsDisplayed().assertIsFocused().state())
            button("Back to Source agreement").assertIsDisplayed()
            goBack()
            compose.waitForIdle()
            gapButton(far).assertIsDisplayed().assertIsFocused()
            assertEquals(before, scrolled(), 2f)
            button("Back to Source agreement").assertDoesNotExist()
            text("Days 32–62 of 90").assertExists()
        }
        // The next Back leaves.
        pressBack()
        text("Your cities").assertIsDisplayed()
    }

    @Test
    fun theWayBackGoesWithANewPageOrAnotherJumpAndOutlivesATurn() {
        openAgreement()
        fun open() {
            gapButton(today.minusDays(3)).performScrollTo().performClick()
            button("Back to Source agreement").assertIsDisplayed()
        }
        open()
        turn(landscape = true)
        button("Back to Source agreement").assertIsDisplayed().performClick()
        compose.waitForIdle()
        gapButton(today.minusDays(3)).assertIsDisplayed().assertIsFocused()
        turn(landscape = false)
        open()
        button("Older").performScrollTo().performClick()
        button("Back to Source agreement").assertDoesNotExist()
        open()
        button("Jump to").performClick()
        sheetRow("Weekly averages").assertExists()
        sheetRow("Humidity").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        button("Back to Source agreement").assertDoesNotExist()
        // It would hide the end of the page.
        open()
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        compose.waitForIdle()
        val end = button("Older").getUnclippedBoundsInRoot().bottom
        assertTrue(end <= button("Back to Source agreement").getUnclippedBoundsInRoot().top)
    }

    /** Nor may the system's bar, which is under it. */
    @Test
    fun thePinnedButtonNeverHidesWhatTheKeyboardIsOn() {
        openAgreement()
        gapButton(today.minusDays(3)).performScrollTo().performClick()
        compose.waitForIdle()
        val back = button("Back to Source agreement")
        repeat(20) {
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
            compose.waitForIdle()
            val focused = compose.onNode(isFocused()).getUnclippedBoundsInRoot()
            assertTrue("Tab $it: $focused", focused.bottom <= back.getUnclippedBoundsInRoot().top)
        }
    }

    @Test
    fun theTableJumpAndTheWayBackMoveTheScreenReader() = withTouchExploration {
        openAgreement()
        val day = today.minusDays(9)
        gapButton(day).performScrollTo().performClick()
        assertReaderOn("the marked row", tableRow(day))
        // The way back is the next stop, before the row's fields. The newest date is open too, above it.
        val back = button("Back to Source agreement").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(back.top >= tableRow(day).getUnclippedBoundsInRoot().bottom)
        assertTrue(back.bottom <= compose.onAllNodesWithContentDescription("Feels like. Day", substring = true)[1].getUnclippedBoundsInRoot().top)
        button("Back to Source agreement").performClick()
        assertReaderOn("the day's button", gapButton(day))
    }

    /**
     * TalkBack takes a page that scrolls for one that a finger moved: once the button it was on is gone, it brings the
     * first row it finds onto the screen and goes there. The jump still has to end on its own row.
     */
    @Test
    fun aScreenReaderThatAnswersTheScrollStillEndsOnTheMarkedRow() = withTouchExploration {
        openAgreement()
        button("Show all 12").performScrollTo().performClick()
        compose.waitForIdle()
        gapButton(far).performScrollTo()
        val before = scrolled()
        compose.mainClock.autoAdvance = false
        gapButton(far).performClick()
        var frames = 0
        while (scrolled() < before + 1_000 && frames++ < 60) compose.mainClock.advanceTimeByFrame()
        // What "show on screen" does, and then the reader's own move.
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1f) }
        compose.mainClock.advanceTimeByFrame()
        val rows = (0L..30L).map { tableRow(today.minusDays(31 + it)).fetchSemanticsNode().id }
        var moved = false
        onReadersView { moved = rows.any { performAction(it, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null) } }
        assertTrue(moved)
        compose.mainClock.autoAdvance = true
        assertReaderOn("the marked row", tableRow(far))
    }

    // --- Explore (spec 0029, phase 3) ---

    private val mild = listOf(40L, 20L, 5L, 2L).map(today::minusDays)

    private fun withMildDays() {
        backend.account.onHistory = { Loaded.Success(Samples.mild(Samples.readings(it.from, it.to), mild.toSet())) }
        backend.demo.onHistory = backend.account.onHistory
    }

    private fun openExplore(name: String) {
        row(name).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun tableButtons() = compose.onAllNodes(hasText("in the table", substring = true) and hasClickAction())
    private fun picked(date: LocalDate, position: Int, count: Int) =
        compose.onNodeWithContentDescription("${Format.day(date)}, good running day, $position of $count")

    @Test
    fun theStoryStepsThroughWeeksAndShowsItsDays() {
        withMildDays()
        start()
        openOslo()
        openExplore("Week in a story")
        text("Dec 23 – Dec 29").performScrollTo().assertIsDisplayed()
        val name = tableButtons()[0].fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }
        button(name).performScrollTo().performClick()
        compose.waitForIdle()
        val day = LocalDate.of(2026, 12, name.filter { it.isDigit() }.toInt())
        assertEquals("Expanded", tableRow(day).assertIsDisplayed().assertIsFocused().state())
        button("Back to Week in a story").performClick()
        compose.waitForIdle()
        button(name).assertIsDisplayed().assertIsFocused()

        button("Next week").performScrollTo().assertIsNotEnabled()
        button("Previous week").performClick()
        text("Dec 16 – Dec 22").assertExists()
        button("Next week").assertIsEnabled().performClick()
        button("Next week").assertIsNotEnabled()
        var steps = 0
        while (compose.onAllNodes(hasText("Previous week") and isEnabled()).fetchSemanticsNodes().isNotEmpty() && steps++ < 10) button("Previous week").performClick()
        button("Previous week").assertIsNotEnabled()
        assertTrue("$steps weeks", steps in 1..5)
    }

    @Test
    fun theArrowsAndTheKeyboardStepThroughGoodDays() {
        withMildDays()
        start()
        openOslo()
        assertTrue(row("Good days").spoken().contains("Good running days"))
        openExplore("Good days")
        // Three of the four are in these 30 days, and the newest is picked.
        picked(mild[3], 3, 3).performScrollTo().assertIsDisplayed()
        val previous = compose.onNodeWithContentDescription("Previous good day")
        val next = compose.onNodeWithContentDescription("Next good day").assertIsNotEnabled()
        previous.performClick()
        picked(mild[2], 2, 3).assertExists()
        // A button only takes focus once a key was used.
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
        previous.performSemanticsAction(SemanticsActions.RequestFocus)
        previous.performKeyInput { pressKey(Key.MoveHome) }
        compose.waitForIdle()
        picked(mild[1], 1, 3).assertExists()
        previous.assertIsNotEnabled()
        next.assertIsFocused()
        next.performKeyInput { pressKey(Key.DirectionRight) }
        picked(mild[2], 2, 3).assertExists()
        button("Show ${Format.day(mild[2])} in the table").performScrollTo().performClick()
        compose.waitForIdle()
        tableRow(mild[2]).assertIsDisplayed().assertIsFocused()
        button("Back to Good days").performClick()
        compose.waitForIdle()
        button("Show ${Format.day(mild[2])} in the table").assertIsDisplayed().assertIsFocused()

        // Another day picked since: the same button, which now names that one.
        button("Show ${Format.day(mild[2])} in the table").performClick()
        compose.waitForIdle()
        next.performScrollTo().performClick()
        button("Back to Good days").performClick()
        compose.waitForIdle()
        button("Show ${Format.day(mild[3])} in the table").assertIsDisplayed().assertIsFocused()

        button("How we count").performScrollTo().performClick()
        compose.onNode(hasText("Run: ", substring = true)).performScrollTo().assertIsDisplayed()
        button("Starry night").performScrollTo().performClick()
        button("Starry night").assertIsSelected()
        assertEquals(RememberedActivity.STARS, application.exploreMemory.activity)
        // A year of squares on a real canvas.
        choosePeriod("Last 12 months")
        button("Run").performScrollTo().performClick()
        // It started last year, so its dates say theirs.
        described("${Format.day(mild[3], true)}, good running day, 4 of 4").performScrollTo().assertIsDisplayed()
    }

    private fun result() = compose.onNode(hasText(", it was ", substring = true))
    private fun result(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun answer(city: String) = compose.onNode(hasText(city) and hasClickAction() and !hasText("Show", substring = true))

    private fun play() {
        button("Play").performScrollTo().performClick()
        compose.waitForIdle()
        card().assertIsDisplayed()
    }

    /** The game's reading, which speaks as one. */
    private fun card() = described(". Temperature ")

    /** Criterion 7, with made-up data. */
    @Test
    fun aFullRoundInTheDemoIsRememberedAfterARestart() {
        withMildDays()
        start(signedIn = false)
        button("Explore a demo account").performScrollTo().performClick()
        openOslo()
        openExplore("Week in a story")
        val fact = tableButtons()[0].fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }
        button(fact).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals("Expanded", described("${fact.removePrefix("Show ").substringBefore(" in ")}. Day (12pm)").assertIsDisplayed().assertIsFocused().state())
        button("Back to Week in a story").performClick()
        compose.waitForIdle()
        button(fact).assertIsDisplayed().assertIsFocused()
        openExplore("Good days")
        button("Cycle").performScrollTo().performClick()
        openExplore("Which city was it?")
        play()
        var right = 0
        var visited = false
        repeat(10) { card ->
            answer("Lisbon").performScrollTo().performClick()
            compose.waitForIdle()
            result().assertIsDisplayed().assertIsFocused()
            val isLisbon = result("it was Lisbon")
            if (isLisbon) right++
            text(if (isLisbon) "(right answer)" else "(your pick)").assertExists()
            if (isLisbon && !visited) {
                visited = true
                val score = "Card ${card + 1} of 10"
                val link = compose.onNode(hasText("in Lisbon's table", substring = true) and hasClickAction())
                val name = link.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }
                link.performScrollTo().performClick()
                compose.waitForIdle()
                compose.waitUntil(5_000) { compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
                text("Lisbon, Portugal").assertExists()
                text("Days 1–30 of 30").assertExists()
                val day = name.removePrefix("Show ").substringBefore(" in ")
                assertEquals("Expanded", described("$day. Day (12pm)").assertIsDisplayed().assertIsFocused().state())
                pressBack()
                button(name).assertIsDisplayed().assertIsFocused()
                assertTrue("the round is kept", result(score))
                turn(landscape = true)
                assertTrue("and outlives a turn", result(score))
                turn(landscape = false)
            }
            button(if (card < 9) "Next" else "See score").performScrollTo().performClick()
            compose.waitForIdle()
        }
        assertTrue("a round without Lisbon is one in thousands", visited)
        text("Round over: $right of 10 right.").assertIsDisplayed().assertIsFocused()
        val best = application.exploreMemory.score!!.best
        assertTrue(best > 0)
        activity.close()
        activity = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForIdle()
        button("Explore a demo account").performScrollTo().performClick()
        openOslo()
        button("Cycle").performScrollTo().assertIsSelected()
        assertTrue(row("Which city was it?").spoken().contains("Best $best"))
        button("Play").assertExists()
    }

    /** 320dp wide at 200% text, where a card and its answers are taller than the screen. */
    private fun onASmallScreen(body: () -> Unit) {
        fun shell(command: String) = instrumentation.uiAutomation.executeShellCommand(command)
            .let { ParcelFileDescriptor.AutoCloseInputStream(it) }.use { it.readBytes().decodeToString().trim() }
        val scale = shell("settings get system font_scale")
        fun waitFor(small: Boolean) = Unit.also {
            val until = SystemClock.uptimeMillis() + 10_000
            fun isSmall() = application.resources.configuration.run { fontScale > 1.9f && screenWidthDp <= 320 }
            while (isSmall() != small && SystemClock.uptimeMillis() < until) SystemClock.sleep(50)
            assertEquals("small screen", small, isSmall())
        }
        try {
            shell("wm size 640x1136")
            shell("wm density 320")
            shell("settings put system font_scale 2.0")
            waitFor(small = true)
            body()
        } finally {
            shell("wm size reset")
            shell("wm density reset")
            if (scale == "null") shell("settings delete system font_scale") else shell("settings put system font_scale $scale")
            waitFor(small = false)
        }
    }

    @Test
    fun focusFollowsTheGameOnASmallScreen() = onASmallScreen {
        withMildDays()
        start()
        openOslo()
        openExplore("Which city was it?")
        play()
        repeat(3) {
            // The last answer, with the header and the top of the card above the screen.
            answer("Lisbon").performScrollTo().performClick()
            compose.waitForIdle()
            result().assertIsDisplayed().assertIsFocused()
            // As far down as Next can still be pressed.
            val next = button("Next").performScrollTo()
            val room = next.getUnclippedBoundsInRoot().top - button("Jump to").getUnclippedBoundsInRoot().bottom - 8.dp
            val pixels = room.value * application.resources.displayMetrics.density
            compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, pixels) }
            row("Which city was it?").assertIsNotDisplayed()
            next.performClick()
            compose.waitForIdle()
            card().assertIsDisplayed().assertIsFocused()
        }
    }

    /** Only Play can take a while. A page that was scrolled meanwhile stays where it is. */
    @Test
    fun aCardThatComesLateLeavesAScrolledPageAlone() {
        withMildDays()
        val works = backend.account.onHistory
        val reply = CompletableDeferred<Unit>()
        backend.account.onHistory = { if (it.cityId == Samples.lisbon.id) reply.await(); works(it) }
        start()
        openOslo()
        openExplore("Which city was it?")
        button("Play").performScrollTo().performClick()
        text("Daily readings").performScrollTo()
        val before = scrolled()
        reply.complete(Unit)
        compose.waitForIdle()
        card().assertExists().assertIsNotFocused()
        assertEquals(before, scrolled(), 0f)
    }

    @Test
    fun aRoundIsGoneAfterSigningOut() {
        withMildDays()
        start()
        openOslo()
        openExplore("Which city was it?")
        play()
        described("More options").performClick()
        text("Sign out").performClick()
        compose.waitForIdle()
        button("Explore a demo account").performScrollTo().performClick()
        openOslo()
        button("Play").performScrollTo().assertIsDisplayed()
        card().assertDoesNotExist()
    }

    @Test
    fun oneCityCannotPlay() {
        backend.account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, Samples.cities.take(1))) }
        start()
        openOslo()
        openExplore("Which city was it?")
        text("Follow at least 2 cities to play.").performScrollTo().assertIsDisplayed()
        button("Play").assertDoesNotExist()
    }

    @Test
    fun theGameAndTheTableJumpsMoveTheScreenReader() = withTouchExploration {
        withMildDays()
        start()
        openOslo()
        openExplore("Week in a story")
        val name = tableButtons()[0].fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }
        button(name).performScrollTo().performClick()
        assertReaderOn("the marked row", described("${name.removePrefix("Show ").substringBefore(" in ")}. Day (12pm)"))
        button("Back to Week in a story").assertIsDisplayed().performClick()
        assertReaderOn("the story's button", button(name))
        openExplore("Which city was it?")
        play()
        assertReaderOn("the card", card())
        answer("Oslo").performScrollTo().performClick()
        assertReaderOn("the answer", result())
        button("Next").performScrollTo().performClick()
        assertReaderOn("the next card", card())
    }

    // --- Every screen ---

    @Test
    fun everyControlHasASpokenName() {
        start(signedIn = false)
        assertAllNamed("Welcome")
        compose.onAllNodes(hasText("Sign in") and hasClickAction())[0].performClick()
        assertAllNamed("Sign in")
        described("Back").performClick()
        button("About").performScrollTo().performClick()
        assertAllNamed("About")
        described("Back").performClick()
        button("Explore a demo account").performScrollTo().performClick()
        assertAllNamed("Your cities")
        openOslo()
        assertAllNamed("History")
        button("Jump to").performClick()
        assertAllNamed("Jump to")
        sheetRow("Satellite pictures").performScrollTo().performClick()
        button("Make a postcard").performScrollTo().performClick()
        assertAllNamed("Postcard")
        described("Back").performClick()
        described("More options").performClick()
        assertAllNamed("More menu")
    }

    private fun assertAllNamed(screen: String) {
        compose.waitForIdle()
        val controls = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertTrue("$screen has controls", controls.isNotEmpty())
        controls.forEach { node ->
            val name = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            assertTrue("$screen: a control without a name at ${node.boundsInRoot}", name.any { it.isNotBlank() })
        }
    }

    /** A screen reader skips over text whose element isn't a stop, and can lose its place around it (docs/qa/0029-android-parity.md). */
    @Test
    fun everythingSpokenIsAStopForAScreenReader() {
        start(signedIn = false)
        assertAllStops("Welcome")
        button("Explore a demo account").performScrollTo().performClick()
        described("details, Oslo").performScrollTo().performClick()
        assertAllStops("Your cities")
        compose.onNode(hasText("Oslo, Oslo, Norway") and hasClickAction()).performScrollTo().performClick()
        choosePeriod("Last 90 days")
        compare("Lisbon, Portugal")
        choosePeriod("Custom range")
        (SectionId.entries.map { it.title } - "Averages" + "Weekly averages").forEach { if (row(it).state() == "Collapsed") row(it).performScrollTo().performClick() }
        assertAllStops("History")
        button("Jump to").performClick()
        assertAllStops("Jump to")
    }

    /** Goes down the [screen] and looks at what Android tells a screen reader about each part of it. */
    private fun assertAllStops(screen: String) {
        compose.waitForIdle()
        val scroll = compose.onAllNodes(hasScrollAction()).onLast()
        fun range() = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        // Not when it is there already: the sheet would close.
        if (range().value() > 0f) scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -100_000f) }
        val skipped = mutableSetOf<String>()
        var stops = 0
        fun look(node: AccessibilityNodeInfoCompat, inStop: Boolean) {
            val isStop = node.isScreenReaderFocusable || node.isFocusable || node.isClickable
            if (isStop) stops++
            val says = node.text ?: node.contentDescription
            // A named list isn't a stop: its name is said with its first item.
            if (!isStop && !inStop && node.collectionInfo == null && node.isVisibleToUser && !says.isNullOrBlank()) skipped += says.toString()
            for (i in 0 until node.childCount) node.getChild(i)?.let { look(it, inStop || isStop) }
        }
        do {
            compose.waitForIdle()
            instrumentation.uiAutomation.waitForIdle(100, 5_000)
            look(AccessibilityNodeInfoCompat.wrap(instrumentation.uiAutomation.rootInActiveWindow), false)
            val more = range().value() < range().maxValue()
            if (more) scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 600f) }
        } while (more)
        assertTrue("$screen has $stops stops", stops > 5)
        assertEquals(screen, emptySet<String>(), skipped)
    }

    @Test
    fun theInstalledAppKeepsItsDataOnThePhone() {
        start()
        val info = application.packageManager.getPackageInfo(application.packageName, PackageManager.GET_PERMISSIONS)
        assertEquals(listOf("android.permission.INTERNET"), info.requestedPermissions?.toList())
        val flags = application.applicationInfo.flags
        assertEquals(0, flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
        assertEquals(0, flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC)
    }
}
