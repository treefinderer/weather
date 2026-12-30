package io.github.treefinderer.weather

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.treefinderer.weather.calc.Format
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.data.SignInResult
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.TemperatureUnit
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** The screens on a device, with made-up data (criteria 9 and 11). */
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
        instrumentation.addMonitor(browser)
        activity = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForIdle()
    }

    @After
    fun close() {
        instrumentation.removeMonitor(browser)
        activity.close()
    }

    private fun text(text: String) = compose.onNodeWithText(text)
    private fun described(text: String) = compose.onNodeWithContentDescription(text, substring = true)
    private fun button(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun openOslo() = compose.onNode(hasText("Oslo, Oslo, Norway") and hasClickAction()).performClick()
    private fun chart() = described("Day and night temperature, ")

    // --- Sign in ---

    @Test
    fun signInShowsErrorsAndFreesTheButton() {
        start(signedIn = false)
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
    fun bothWebsiteButtonsOpenTheSite() {
        start(signedIn = false)
        button("Create account").performScrollTo().performClick()
        button("Forgot password?").performScrollTo().performClick()
        assertEquals(List(2) { "https://treefinderer.github.io/weather/" }, opened)
    }

    @Test
    fun aboutShowsTheCreditsAndItsLinksOpen() {
        start(signedIn = false)
        button("About").performScrollTo().performClick()
        text("Weather data from Open-Meteo and MET Norway. Weather Insights records past readings; it doesn't forecast.").assertIsDisplayed()
        text("Average is calculated by this app.").assertIsDisplayed()
        listOf("Open-Meteo", "MET Norway", "CC BY 4.0").forEach { button(it).performScrollTo().performClick() }
        assertEquals(listOf("https://open-meteo.com/", "https://api.met.no/", "https://creativecommons.org/licenses/by/4.0/"), opened)
        described("Back").performClick()
        button("Sign in").assertExists()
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
        button("Sign in").assertExists()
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
    fun noCitiesOffersTheWebsite() {
        backend.account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, emptyList())) }
        start()
        text("No cities yet. Add cities on the website.").assertIsDisplayed()
        button("Open the website").performClick()
        assertEquals(listOf("https://treefinderer.github.io/weather/"), opened)
    }

    @Test
    fun signOutReturnsToSignIn() {
        start()
        described("More options").performClick()
        button("Sign out").performClick()
        button("Sign in").assertExists()
        assertEquals(1, backend.signOutRequests)
    }

    // --- History ---

    @Test
    fun historyLoadsFailsAndRecovers() {
        val works = backend.account.onHistory
        backend.account.onHistory = { Loaded.Failed }
        start()
        openOslo()
        text("Couldn't load the history. Check your connection and try again.").assertIsDisplayed()
        backend.account.onHistory = { Loaded.Success(emptyList()) }
        button("Try again").performClick()
        text("No readings in this period. Readings are recorded at 12am and 12pm local time.").assertIsDisplayed()
        backend.account.onHistory = works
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
        val row = described("${Format.day(today.minusDays(1))}. Day (12pm)").performScrollTo()
        assertEquals("Collapsed", row.state())
        row.performClick()
        assertEquals("Expanded", row.state())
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
        text("Tap the chart to see a date.").assertExists()

        // Taps near the right edge pick the newest date, then clear it.
        chart().performTouchInput { click(centerRight.copy(x = right - 8)) }
        text("Tap the chart to see a date.").assertDoesNotExist()
        assertEquals(2, compose.onAllNodes(hasContentDescription(readout(today))).fetchSemanticsNodes().size)
        chart().performTouchInput { click(centerRight.copy(x = right - 8)) }
        text("Tap the chart to see a date.").assertExists()

        // A screen reader's actions.
        val previous = chart().fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == "Previous date" }
        compose.runOnIdle { previous.action() }
        compose.waitForIdle()
        assertPicked(today)

        // A keyboard.
        chart().performSemanticsAction(SemanticsActions.RequestFocus)
        chart().performKeyInput { pressKey(Key.DirectionLeft) }
        assertPicked(today.minusDays(1))
        chart().performKeyInput { pressKey(Key.MoveHome) }
        assertPicked(today.minusDays(29))
        chart().performKeyInput { pressKey(Key.Escape) }
        text("Tap the chart to see a date.").assertExists()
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

    /** The readout says the date in the same words as its table row. */
    private fun assertPicked(date: LocalDate) =
        assertEquals("$date", 2, compose.onAllNodes(hasContentDescription(readout(date))).fetchSemanticsNodes().size)

    @Test
    fun aNewActivityKeepsTheEmailAndTheScreenButNotThePassword() {
        start(signedIn = false)
        compose.onNode(hasSetTextAction() and hasText("Email")).performTextInput("person@example.com")
        compose.onNode(hasSetTextAction() and hasText("Password")).performTextInput("made-up")
        activity.recreate()
        text("person@example.com").assertExists()
        assertEquals("", passwordField())

        button("Explore a demo account").performScrollTo().performClick()
        openOslo()
        choosePeriod("Last 90 days")
        button("Older").performScrollTo().performClick()
        activity.recreate()
        text("Days 32–62 of 90").assertExists()
    }

    private fun passwordField() =
        compose.onNode(hasSetTextAction() and hasText("Password")).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    // --- Every screen ---

    @Test
    fun everyControlHasASpokenName() {
        start(signedIn = false)
        assertAllNamed("Sign in")
        button("About").performScrollTo().performClick()
        assertAllNamed("About")
        described("Back").performClick()
        button("Explore a demo account").performScrollTo().performClick()
        assertAllNamed("Your cities")
        openOslo()
        assertAllNamed("History")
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
