package io.github.treefinderer.weather

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.util.SparseArray
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.text.InputType
import androidx.compose.runtime.State
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.treefinderer.weather.calc.ChatText
import io.github.treefinderer.weather.calc.CityText
import io.github.treefinderer.weather.calc.EmailText
import io.github.treefinderer.weather.data.Change
import io.github.treefinderer.weather.data.ChatReply
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.data.WriteResult
import io.github.treefinderer.weather.model.AlertRange
import io.github.treefinderer.weather.model.AlertRule
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val LEAVE = "Leave without saving?"

/** Email settings, range alerts and the chat on a device, against fakes only (spec 0029, phase 6). */
@RunWith(AndroidJUnit4::class)
class EmailChatAppTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val application = instrumentation.targetContext.applicationContext as FakeBackendApplication
    private val backend = FakeBackend().also { application.backend = it }
    private lateinit var activity: ActivityScenario<MainActivity>
    private val account get() = backend.account
    private val alerts = Samples.email.alerts

    private fun start(signedIn: Boolean = true) {
        backend.hasSession = signedIn
        instrumentation.setInTouchMode(true)
        activity = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForIdle()
    }

    @After
    fun close() = activity.close()

    private fun text(text: String) = compose.onNodeWithText(text)
    private fun described(text: String) = compose.onNodeWithContentDescription(text, substring = true)
    private fun button(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun title(text: String) = compose.onNode(hasText(text) and isHeading())
    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label))
    private fun row(text: String) = compose.onNode(hasText(text) and isToggleable())
    private fun inDialog(text: String) = compose.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(isDialog()))
    private fun SemanticsNodeInteraction.typed() = fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun key(code: Int) {
        // The key doesn't wait for what the last tap changes.
        compose.waitForIdle()
        instrumentation.sendKeyDownUpSync(code)
        compose.waitForIdle()
    }

    /** The system's Back reaches the app a moment later, and the dialog comes in its own window. */
    private fun waitForDialog() {
        compose.waitUntil(5_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }

    private fun more(item: String) {
        described("More options").performClick()
        button(item).performClick()
        compose.waitForIdle()
    }

    private fun openEmail() {
        start()
        more("Settings")
        button("Email notifications").performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun choose(field: String, value: String) {
        button(field).performScrollTo().performClick()
        compose.waitForIdle()
        button(value).performScrollTo().performClick()
        compose.waitForIdle()
    }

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

    // --- Settings ---

    @Test
    fun theSettingsAreEditedAndSaved() {
        val reply = CompletableDeferred<WriteResult>()
        account.onWrite = { reply.await() }
        openEmail()
        title("Email notifications").assertIsDisplayed()
        row("Send me email notifications").assertIsOn()
        choose("Send time", "09:00")
        row("Daily digest").performScrollTo().assertIsOn().performClick()
        row("Weekly digest").performScrollTo().performClick()
        choose("Day", "Sunday")
        row("Lisbon").performScrollTo().assertIsOn().performClick()
        button("Save notifications").performScrollTo().performClick()
        button("Saving…").assertExists()
        row("Oslo").assertIsNotEnabled()
        reply.complete(WriteResult.Success(EmailText.SAVED))
        compose.waitForIdle()
        text(EmailText.SAVED).assertIsDisplayed()
        row("Lisbon").assertIsOff().assertIsEnabled()
        val expected = Samples.email.settings!!.copy(sendHour = 9, daily = false, weekly = true, weeklyDay = 7, cityIds = listOf(Samples.oslo.id))
        assertEquals(listOf<Change>(Change.SaveEmail(expected)), account.writes)
        described("Back").performClick()
        text(LEAVE).assertDoesNotExist()
        title("Settings").assertIsDisplayed()
    }

    @Test
    fun leavingWithUnsavedValuesAsksFirst() {
        openEmail()
        row("Daily digest").performScrollTo().performClick()
        key(KeyEvent.KEYCODE_BACK)
        waitForDialog()
        text(LEAVE).assertIsDisplayed()
        inDialog("Stay").assertIsFocused().performClick()
        text(LEAVE).assertDoesNotExist()
        row("Daily digest").assertIsOff()
        described("Back").performClick()
        text(LEAVE).assertIsDisplayed()
        key(KeyEvent.KEYCODE_BACK)
        text(LEAVE).assertDoesNotExist()
        title("Email notifications").assertExists()
        // Changed back is nothing to lose.
        row("Daily digest").performScrollTo().performClick()
        key(KeyEvent.KEYCODE_BACK)
        title("Settings").assertIsDisplayed()
        button("Email notifications").performScrollTo().performClick()
        row("Daily digest").performScrollTo().performClick()
        described("Back").performClick()
        inDialog("Leave").performClick()
        compose.waitForIdle()
        title("Settings").assertIsDisplayed()
        button("Email notifications").performScrollTo().performClick()
        row("Daily digest").performScrollTo().assertIsOn()
        assertTrue(account.writes.isEmpty())
    }

    @Test
    fun unsavedValuesSurviveTurningAndTheScreensOnTop() {
        openEmail()
        row("Weekly digest").performScrollTo().performClick()
        turn(landscape = true)
        row("Weekly digest").performScrollTo().assertIsOn()
        button("Timezone").performScrollTo().performClick()
        field("Search timezones").performTextInput("new york")
        // On a turned phone the keyboard covers what was found.
        field("Search timezones").performImeAction()
        compose.waitForIdle()
        button("America/New York").performClick()
        compose.waitForIdle()
        turn(landscape = false)
        row("Weekly digest").performScrollTo().assertIsOn()
        compose.onNode(hasText("America/New York") and hasClickAction()).assertExists()
        assertEquals("loaded once", 1, account.emailRequests)
        described("Back").performClick()
        turn(landscape = true)
        text(LEAVE).assertIsDisplayed()
    }

    /** The second tap comes while the screen is still leaving. */
    @Test
    fun aSecondTapDoesNotAlsoLeaveTheSettings() {
        openEmail()
        row("Weekly digest").performScrollTo().performClick()
        listOf("Timezone", "Add an alert").forEach { opener ->
            button(opener).performScrollTo().performClick()
            compose.waitForIdle()
            tapTwice(described("Back"))
        }
        button("Timezone").performScrollTo().performClick()
        field("Search timezones").performTextInput("tokyo")
        compose.waitForIdle()
        tapTwice(button("Asia/Tokyo"))
        compose.onNode(hasText("Timezone") and hasText("Asia/Tokyo")).assertExists()
        described("Back").performClick()
        text(LEAVE).assertIsDisplayed()
    }

    private fun tapTwice(control: SemanticsNodeInteraction) {
        compose.mainClock.autoAdvance = false
        repeat(2) { control.performClick() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        title("Email notifications").assertExists()
        row("Weekly digest").assertIsOn()
    }

    @Test
    fun leavingDuringASaveLosesNothingWhenItFails() {
        val reply = CompletableDeferred<WriteResult>()
        account.onWrite = { reply.await() }
        openEmail()
        row("Weekly digest").performScrollTo().performClick()
        button("Save notifications").performScrollTo().performClick()
        described("Back").performClick()
        text(LEAVE).assertDoesNotExist()
        title("Settings").assertIsDisplayed()
        reply.complete(WriteResult.Failed(EmailText.SAVE_FAILED))
        compose.waitForIdle()
        text(EmailText.SAVE_FAILED).assertIsDisplayed()
        button("Email notifications").performScrollTo().performClick()
        row("Weekly digest").performScrollTo().assertIsOn()
        key(KeyEvent.KEYCODE_BACK)
        waitForDialog()
        text(LEAVE).assertIsDisplayed()
    }

    @Test
    fun onlyRegionsAndUtcAreOfferedAsTimezones() {
        openEmail()
        button("Timezone").performScrollTo().performClick()
        field("Search timezones").performTextInput("oslo")
        compose.onNode(hasText("Europe/Oslo") and hasClickAction()).assertIsSelected()
        field("Search timezones").performTextReplacement("est")
        text("EST").assertDoesNotExist()
        field("Search timezones").performTextReplacement("zzz")
        text("No timezones found.").assertIsDisplayed()
        field("Search timezones").performTextReplacement("utc")
        button("UTC").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Timezone") and hasText("UTC")).assertExists()
    }

    @Test
    fun switchedOffOnlyTheSwitchAndSaveWork() {
        openEmail()
        row("Send me email notifications").performClick()
        listOf("Daily digest", "Weekly digest", "Oslo").forEach { row(it).assertIsNotEnabled() }
        button("Send time").assertIsNotEnabled()
        button("Add an alert").assertIsNotEnabled()
        compose.onAllNodes(hasContentDescription("Delete alert", substring = true)).assertCountEquals(2)
        button("Save notifications").performScrollTo().assertIsEnabled()
    }

    @Test
    fun aDigestNeedsACityAndAnOpenOutcomeIsCheckedFirst() {
        openEmail()
        listOf("Oslo", "Lisbon").forEach { row(it).performScrollTo().performClick() }
        button("Save notifications").performScrollTo().performClick()
        text(EmailText.CHOOSE_CITY).assertIsDisplayed()
        row("Oslo").performScrollTo().performClick()
        account.onWrite = { WriteResult.Unknown(CityText.CHECKING) }
        account.onCheck = { WriteResult.Unknown(CityText.CHECK_FAILED) }
        button("Save notifications").performScrollTo().performClick()
        text(CityText.CHECK_FAILED).assertIsDisplayed()
        text(EmailText.CHOOSE_CITY).assertDoesNotExist()
        button("Save notifications").assertDoesNotExist()
        row("Oslo").assertIsNotEnabled()
        account.onCheck = { WriteResult.Success(EmailText.SAVED) }
        button("Try again").performScrollTo().performClick()
        text(EmailText.SAVED).assertIsDisplayed()
        assertEquals(1, account.writes.size)
    }

    @Test
    fun otherAccountsAndLostConnectionsSaySo() {
        account.onEmail = { Loaded.Failed }
        openEmail()
        text(EmailText.LOAD_FAILED).assertIsDisplayed()
        account.onEmail = { Loaded.Success(Samples.email.copy(allowed = false)) }
        button("Try again").performClick()
        compose.waitForIdle()
        text(EmailText.NOT_ALLOWED).assertIsDisplayed()
        button("Save notifications").assertDoesNotExist()
        text("Range alerts").assertDoesNotExist()
    }

    @Test
    fun withoutCitiesThereIsNothingToChooseOrAlert() {
        account.onEmail = { Loaded.Success(Samples.email.copy(alerts = emptyList(), cities = emptyList())) }
        openEmail()
        compose.onAllNodes(hasText(EmailText.NO_CITIES)).assertCountEquals(2)
        button("Add an alert").assertDoesNotExist()
        button("Save notifications").performScrollTo().assertIsEnabled()
    }

    // --- Range alerts ---

    @Test
    fun anAlertIsAdded() {
        val reply = CompletableDeferred<WriteResult>()
        account.onWrite = { reply.await() }
        openEmail()
        button("Add an alert").performScrollTo().performClick()
        compose.waitForIdle()
        button("Add alert").performScrollTo().performClick()
        compose.onAllNodes(hasText(EmailText.NUMBER, substring = true)).assertCountEquals(2)
        // What a screen reader says of each field.
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Error, EmailText.NUMBER)).assertCountEquals(2)
        field("Min (°C)").assertIsFocused()
        choose("City", "Lisbon")
        choose("Measure", "Wind")
        field("Min (km/h)").performScrollTo().performTextInput("4,5")
        field("Max (km/h)").performScrollTo().performTextInput("36")
        turn(landscape = true)
        assertEquals("4,5" to "36", field("Min (km/h)").typed() to field("Max (km/h)").typed())
        turn(landscape = false)
        field("Max (km/h)").performScrollTo().performImeAction()
        compose.waitForIdle()
        button("Adding…").assertExists()
        val range = AlertRange(Samples.lisbon.id, "wind", "outside", "both", 1.25, 10.0)
        assertEquals(listOf<Change>(Change.AddAlert(range, setOf(1, 2))), account.writes)
        reply.complete(WriteResult.Success(EmailText.ADDED, AlertRule(3, range)))
        compose.waitForIdle()
        text(EmailText.ADDED).assertIsDisplayed()
        assertEquals("" to "", field("Min (km/h)").typed() to field("Max (km/h)").typed())
        described("Back").performClick()
        compose.waitForIdle()
        compose.onAllNodes(hasContentDescription("Delete alert", substring = true)).assertCountEquals(3)
        text(EmailText.ADDED).assertDoesNotExist()
    }

    @Test
    fun anOpenAddIsCheckedAndNeverSentTwice() {
        account.onWrite = { WriteResult.Unknown(CityText.CHECKING) }
        account.onCheck = { WriteResult.Unknown(CityText.CHECK_FAILED) }
        openEmail()
        button("Add an alert").performScrollTo().performClick()
        field("Min (°C)").performScrollTo().performTextInput("-5")
        field("Max (°C)").performScrollTo().performTextInput("5")
        button("Add alert").performScrollTo().performClick()
        compose.waitForIdle()
        text(CityText.CHECK_FAILED).assertExists()
        button("Add alert").assertDoesNotExist()
        account.onCheck = { WriteResult.Failed(EmailText.ADD_FAILED) }
        button("Try again").performScrollTo().performClick()
        text(EmailText.ADD_FAILED).assertExists()
        assertEquals("-5", field("Min (°C)").typed())
        button("Add alert").assertExists()
        assertEquals(1, account.writes.size)
    }

    @Test
    fun deletingAsksFirstAndGoesToTheNextAlert() {
        val reply = CompletableDeferred<WriteResult>()
        account.onWrite = { reply.await() }
        openEmail()
        fun delete(city: String) = compose.onNode(hasContentDescription("Delete alert", substring = true) and hasContentDescription(city, substring = true))
        delete("Oslo").performScrollTo().performClick()
        text("Delete this alert?").assertIsDisplayed()
        inDialog("Cancel").assertIsFocused().performClick()
        assertTrue(account.writes.isEmpty())
        delete("Oslo").performClick()
        inDialog("Delete").performClick()
        compose.waitForIdle()
        described("Deleting…").assertIsNotEnabled()
        reply.complete(WriteResult.Success(""))
        compose.waitForIdle()
        delete("Oslo").assertDoesNotExist()
        delete("Lisbon").assertIsFocused().performClick()
        inDialog("Delete").performClick()
        compose.waitForIdle()
        button("Add an alert").assertIsFocused()
        assertEquals(listOf<Change>(Change.DeleteAlert(1), Change.DeleteAlert(2)), account.writes)
    }

    @Test
    fun atTwentyAlertsThereIsNoButtonForMore() {
        account.onEmail = { Loaded.Success(Samples.email.copy(alerts = (1L..20L).map { alerts[0].copy(id = it) })) }
        openEmail()
        text(EmailText.LIMIT).performScrollTo().assertIsDisplayed()
        button("Add an alert").assertDoesNotExist()
    }

    /** Some keyboards only have a minus when the field asks for signed numbers. */
    @Test
    fun theNumberKeyboardHasAMinus() {
        openEmail()
        button("Add an alert").performScrollTo().performClick()
        field("Min (°C)").performScrollTo().performClick()
        compose.waitForIdle()
        var type = 0
        activity.onActivity { screen ->
            val info = EditorInfo()
            screen.window.decorView.findFocus()?.onCreateInputConnection(info)
            type = info.inputType
        }
        val signed = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        assertEquals(signed, type and signed)
    }

    // --- Chat ---

    private val question get() = compose.onNode(hasSetTextAction() and hasText(ChatText.FIELD))

    private fun ask(text: String) {
        question.performTextInput(text)
        button("Send").performClick()
        compose.waitForIdle()
    }

    /** Everything in a saved state, as text. */
    @Suppress("DEPRECATION")
    private fun contents(value: Any?): String = when (value) {
        is Bundle -> value.keySet().joinToString { "$it=${contents(value.get(it))}" }
        is Iterable<*> -> value.joinToString { contents(it) }
        is Array<*> -> value.joinToString { contents(it) }
        is Map<*, *> -> value.entries.joinToString { "${contents(it.key)}=${contents(it.value)}" }
        is SparseArray<*> -> (0 until value.size()).joinToString { contents(value.valueAt(it)) }
        is State<*> -> contents(value.value)
        else -> "$value"
    }

    @Test
    fun aQuestionIsAskedAndAnswered() {
        val reply = CompletableDeferred<ChatReply>()
        backend.assistant.onAsk = { reply.await() }
        start()
        more(ChatText.TITLE)
        title(ChatText.TITLE).assertIsDisplayed()
        described(ChatText.GREETING_SIGNED_IN).assertIsDisplayed()
        text("5 questions left today").assertIsDisplayed()
        text(ChatText.NOTE).assertIsDisplayed()
        text(ChatText.CREDIT).assertIsDisplayed()
        ask("How warm was <b>Oslo</b>?")
        described("You: How warm was <b>Oslo</b>?").assertIsDisplayed()
        described(ChatText.THINKING).assertIsDisplayed()
        button("Send").assertIsNotEnabled()
        turn(landscape = true)
        reply.complete(ChatReply.Answer("It was *4* degrees.", 4))
        compose.waitForIdle()
        described("Assistant: It was *4* degrees.").assertIsDisplayed()
        turn(landscape = false)
        text("4 questions left today").assertIsDisplayed()
        assertEquals("", question.typed())
        question.performTextInput("A draft")
        activity.onActivity {
            val kept = Bundle().also { out -> instrumentation.callActivityOnSaveInstanceState(it, out) }
            listOf("Oslo</b>", "degrees", "A draft").forEach { said -> assertFalse(said, said in contents(kept)) }
        }
        // The test has stopped this screen by asking for its state.
        activity.recreate()
        compose.waitForIdle()
        // Closing and opening it keeps the conversation, and asks for nothing.
        described("Back").performClick()
        more(ChatText.TITLE)
        described("It was *4* degrees.").assertIsDisplayed()
        assertEquals(1 to 1, backend.assistant.asked.size to backend.assistant.counts)
        described("Back").performClick()
        more("Sign out")
        compose.onAllNodes(hasText("Sign in") and hasClickAction())[0].performClick()
        button(ChatText.TITLE).performScrollTo().performClick()
        compose.waitForIdle()
        described("degrees").assertDoesNotExist()
        described(ChatText.GREETING_SIGNED_OUT).assertIsDisplayed()
        assertEquals("", question.typed())
    }

    /** On a turned phone the keyboard would otherwise leave no room for what is typed. */
    @Test
    fun theFieldStaysInSightAboveTheKeyboard() {
        start()
        more(ChatText.TITLE)
        turn(landscape = true)
        question.performClick()
        var top = 0
        compose.waitUntil("the keyboard is up", 10_000) {
            activity.onActivity {
                val insets = ViewCompat.getRootWindowInsets(it.window.decorView)!!
                val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                top = if (keyboard > 0) it.window.decorView.height - keyboard else 0
            }
            top > 0
        }
        question.performTextInput("Typed")
        compose.waitForIdle()
        val shown = question.assertIsFocused().fetchSemanticsNode().let { it.boundsInRoot.bottom to it.boundsInRoot.height / it.size.height }
        assertTrue("${shown.first} is above $top", shown.first <= top)
        assertEquals("nothing of it is cut off", 1f, shown.second, 0.02f)
    }

    @Test
    fun aLostReplyAndTheLimitSaySo() {
        backend.assistant.onAsk = { ChatReply.Unavailable }
        start()
        more(ChatText.TITLE)
        ask("First")
        described(ChatText.UNAVAILABLE).assertIsDisplayed()
        described("You: First").assertExists()
        assertEquals(1, backend.assistant.asked.size)
        backend.assistant.onAsk = { ChatReply.Limit(null) }
        question.performTextInput("Second")
        key(KeyEvent.KEYCODE_ENTER)
        described(ChatText.limit(null)).assertIsDisplayed()
        // Switched off, it can't be told apart by what it can do.
        compose.onNode(hasText(ChatText.FIELD)).assertIsNotEnabled()
        button("Send").assertIsNotEnabled()
        text("0 questions left today").assertExists()
        assertEquals(2, backend.assistant.asked.size)
    }

    // --- Everywhere ---

    @Test
    fun theDemoHasNeitherEmailNorChat() {
        start(signedIn = false)
        button("Explore a demo account").performScrollTo().performClick()
        compose.waitForIdle()
        described("More options").performClick()
        listOf("Settings", ChatText.TITLE, "Email notifications").forEach { text(it).assertDoesNotExist() }
        assertEquals(0 to 0, account.emailRequests to backend.assistant.counts)
    }

    /** The demo is entered after Sign in, which has chat, and stays without it when turned and after Back. */
    @Test
    fun theDemoStaysWithoutChatAfterSignInTurningAndBack() {
        start(signedIn = false)
        compose.onAllNodes(hasText("Sign in") and hasClickAction())[0].performClick()
        button(ChatText.TITLE).performScrollTo().assertIsDisplayed()
        described("Back").performClick()
        button("Explore a demo account").performScrollTo().performClick()
        compose.waitForIdle()
        fun assertNeither() {
            described("More options").performClick()
            listOf("Settings", ChatText.TITLE).forEach { text(it).assertDoesNotExist() }
            key(KeyEvent.KEYCODE_BACK)
        }
        turn(landscape = true)
        assertNeither()
        turn(landscape = false)
        button("About").assertDoesNotExist()
        described("More options").performClick()
        button("About").performClick()
        described("Back").performClick()
        compose.waitForIdle()
        assertNeither()
        assertEquals(0 to 0, account.emailRequests to backend.assistant.counts)
    }

    @Test
    fun theNewScreensNameTheirControls() {
        openEmail()
        assertAllNamed("Email")
        button("Timezone").performScrollTo().performClick()
        assertAllNamed("Timezone")
        described("Back").performClick()
        button("Add an alert").performScrollTo().performClick()
        assertAllNamed("Add an alert")
        described("Back").performClick()
        described("Back").performClick()
        described("Back").performClick()
        more(ChatText.TITLE)
        assertAllNamed("Chat")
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
}
