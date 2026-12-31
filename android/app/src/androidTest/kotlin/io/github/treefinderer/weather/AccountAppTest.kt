package io.github.treefinderer.weather

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.SparseArray
import android.view.KeyEvent
import android.view.WindowManager
import androidx.compose.runtime.State
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.treefinderer.weather.calc.AccountText
import io.github.treefinderer.weather.calc.CityText
import io.github.treefinderer.weather.data.Change
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.data.SignInResult
import io.github.treefinderer.weather.data.SignUpResult
import io.github.treefinderer.weather.data.WriteResult
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.Place
import io.github.treefinderer.weather.model.TemperatureUnit
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Cities and the account on a device, against fakes only (spec 0029, phase 4). */
@RunWith(AndroidJUnit4::class)
class AccountAppTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val application = instrumentation.targetContext.applicationContext as FakeBackendApplication
    private val backend = FakeBackend().also { application.backend = it }
    private lateinit var activity: ActivityScenario<MainActivity>
    private val paris = Place(2988507, "Paris", "Île-de-France", "France", 48.85, 2.35, "Europe/Paris")
    private val texas = Place(4717560, "Paris", "Texas", "United States", 33.66, -95.56, "America/Chicago")

    private fun start(signedIn: Boolean = true) {
        backend.hasSession = signedIn
        // Keys that an earlier test sent would still count as the way in.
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
    private fun SemanticsNodeInteraction.typed() = fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun suggestion(place: Place, status: String = "") = compose.onNode(hasContentDescription(place.label + status) and hasClickAction())

    private fun more(item: String) {
        described("More options").performClick()
        button(item).performClick()
        compose.waitForIdle()
    }

    private fun search(query: String = "Paris") {
        field("Search for a city").performTextInput(query)
        field("Search for a city").performImeAction()
        compose.waitForIdle()
    }

    private fun startSearching() {
        backend.onFind = { listOf(paris, texas) }
        start()
        button("Search for a city").performClick()
        search()
    }

    private fun startAtSignUp() {
        start(signedIn = false)
        compose.onAllNodesWithText("Get started")[0].performScrollTo().performClick()
    }

    private fun startAtSignIn() {
        start(signedIn = false)
        compose.onAllNodes(hasText("Sign in") and hasClickAction())[0].performClick()
    }

    // --- Search and add ---

    @Test
    fun aCityIsFoundAndAdded() {
        val reply = CompletableDeferred<WriteResult>()
        backend.account.onWrite = { reply.await() }
        startSearching()
        text("2 suggestions available.").assertIsDisplayed()
        suggestion(paris).performClick()
        suggestion(paris, ", adding").assertIsNotEnabled()
        suggestion(texas).assertIsNotEnabled()
        reply.complete(WriteResult.Success(CityText.added("Paris")))
        compose.waitForIdle()
        text("Added Paris.").assertIsDisplayed()
        assertEquals("", field("Search for a city").assertIsFocused().typed())
        search()
        text("Added Paris.").assertDoesNotExist()
        suggestion(paris, ", already added").assertIsNotEnabled()
        suggestion(texas).assertIsEnabled()
        described("Back").performClick()
        text("3 of 10 cities").assertIsDisplayed()
        compose.onNode(hasText("Paris, Île-de-France, France") and hasClickAction()).performScrollTo().assertIsDisplayed()
        assertEquals(listOf<Change>(Change.Add(paris)), backend.account.writes)
    }

    @Test
    fun searchSaysWhatWentWrong() {
        start()
        button("Search for a city").performClick()
        search("P")
        text(CityText.SHORT).assertIsDisplayed()
        search("aris")
        text(CityText.nothingFound("Paris")).assertIsDisplayed()
        backend.onFind = { null }
        search(" x")
        text(CityText.SEARCH_FAILED).assertIsDisplayed()
    }

    @Test
    fun addingFailsAndTheTypedTextStays() {
        backend.account.onWrite = { WriteResult.Failed(CityText.ADD_FAILED) }
        startSearching()
        suggestion(paris).performClick()
        text(CityText.ADD_FAILED).assertIsDisplayed()
        assertEquals("Paris", field("Search for a city").typed())
        suggestion(paris).assertIsEnabled()
    }

    @Test
    fun atTenCitiesTheLimitTakesTheSearchsPlace() {
        val nine = (1L..9L).map { CityWithLatest(Samples.oslo.copy(id = it, name = "City $it"), emptyList()) }
        backend.account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, nine)) }
        startSearching()
        suggestion(paris).performClick()
        compose.waitForIdle()
        text(CityText.LIMIT).assertIsDisplayed()
        field("Search for a city").assertDoesNotExist()
        described("Back").performClick()
        text("10 of 10 cities").assertIsDisplayed()
        text(CityText.LIMIT).assertIsDisplayed()
        button("Search for a city").assertDoesNotExist()
    }

    @Test
    fun anOpenOutcomeIsCheckedFirst() {
        val check = CompletableDeferred<WriteResult>()
        backend.account.onWrite = { WriteResult.Unknown(CityText.CHECKING) }
        backend.account.onCheck = { check.await() }
        startSearching()
        suggestion(paris).performClick()
        text(CityText.CHECKING).assertIsDisplayed()
        check.complete(WriteResult.Unknown(CityText.CHECK_FAILED))
        compose.waitForIdle()
        text(CityText.CHECK_FAILED).assertIsDisplayed()
        suggestion(texas).assertIsNotEnabled()
        backend.account.onCheck = { WriteResult.Success(CityText.added("Paris")) }
        button("Try again").performClick()
        text("Added Paris.").assertIsDisplayed()
        assertEquals(1, backend.account.writes.size)
        assertEquals(2, backend.account.checks.size)
    }

    @Test
    fun anOutcomeFindsTheUserOnAnotherScreen() {
        val reply = CompletableDeferred<WriteResult>()
        backend.account.onWrite = { reply.await() }
        startSearching()
        suggestion(paris).performClick()
        described("Back").performClick()
        more("About")
        reply.complete(WriteResult.Success(CityText.added("Paris")))
        compose.waitForIdle()
        text("Added Paris.").assertIsDisplayed()
        // The page's last button can still be seen whole.
        val last = button("Source code on GitHub").performScrollTo().assertIsDisplayed().fetchSemanticsNode()
        assertTrue(last.boundsInRoot.bottom <= text("Added Paris.").fetchSemanticsNode().boundsInRoot.top)
        assertEquals(last.size.height.toFloat(), last.boundsInRoot.height, 1f)
        described("Close").performClick()
        text("Added Paris.").assertDoesNotExist()
        described("Back").performClick()
        text("3 of 10 cities").assertExists()
        text("Added Paris.").assertDoesNotExist()
    }

    // --- Remove ---

    private fun askToRemove(city: String) {
        if (compose.onAllNodes(hasContentDescription("Show details, $city")).fetchSemanticsNodes().isNotEmpty()) {
            described("Show details, $city").performScrollTo().performClick()
        }
        described("Remove, $city").performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun confirm() {
        compose.onNode(hasText("Remove") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        compose.waitForIdle()
    }

    @Test
    fun removeAsksFirstAndThenGoesToTheNextCard() {
        val reply = CompletableDeferred<WriteResult>()
        backend.account.onWrite = { reply.await() }
        start()
        askToRemove("Oslo")
        text("Remove Oslo?").assertIsDisplayed()
        text("Its range alerts are deleted too. You can add the city again later.").assertIsDisplayed()
        button("Cancel").assertIsFocused().performClick()
        text("Remove Oslo?").assertDoesNotExist()
        assertTrue(backend.account.writes.isEmpty())
        askToRemove("Oslo")
        confirm()
        described("Removing…, Oslo").assertIsDisplayed().assertIsNotEnabled()
        reply.complete(WriteResult.Success(CityText.removed("Oslo")))
        compose.waitForIdle()
        text("Removed Oslo.").assertExists()
        text("1 of 10 cities").assertExists()
        compose.onNode(hasText("Lisbon, Portugal") and hasClickAction()).assertIsFocused()
        assertEquals(listOf<Change>(Change.Remove(Samples.oslo)), backend.account.writes)

        // After the last one only the button for a new one is left.
        askToRemove("Lisbon")
        confirm()
        text(CityText.EMPTY).assertIsDisplayed()
        button("Search for a city").assertIsFocused()
    }

    @Test
    fun removingFailsOrCannotBeChecked() {
        backend.account.onWrite = { WriteResult.Failed(CityText.REMOVE_FAILED) }
        start()
        askToRemove("Oslo")
        confirm()
        text(CityText.REMOVE_FAILED).performScrollTo().assertIsDisplayed()
        backend.account.onWrite = { WriteResult.Unknown(CityText.CHECKING) }
        backend.account.onCheck = { WriteResult.Unknown(CityText.CHECK_FAILED) }
        askToRemove("Oslo")
        confirm()
        text(CityText.CHECK_FAILED).performScrollTo().assertIsDisplayed()
        described("Remove, Oslo").assertDoesNotExist()
        backend.account.onCheck = { WriteResult.Success(CityText.removed("Oslo")) }
        button("Try again").performScrollTo().performClick()
        text("Removed Oslo.").assertExists()
        assertEquals(2, backend.account.writes.size)
    }

    // --- Settings ---

    @Test
    fun theUnitIsSavedAndRedrawsEveryNumber() {
        val reply = CompletableDeferred<WriteResult>()
        backend.account.onWrite = { reply.await() }
        start()
        more("Settings")
        text("test@example.com", substring = true).assertIsDisplayed()
        button("°C").assertIsSelected()
        button("°F").performClick()
        button("°F").assertIsSelected().assertIsEnabled()
        text("Saving…").assertIsDisplayed()
        // Presses meanwhile send nothing.
        listOf("°C", "°F").forEach { button(it).performClick() }
        assertEquals(1, backend.account.writes.size)
        reply.complete(WriteResult.Success(AccountText.UNIT_SAVED))
        compose.waitForIdle()
        text("Saved").assertIsDisplayed()
        backend.account.onWrite = { WriteResult.Failed(AccountText.UNIT_FAILED) }
        button("°C").performClick()
        text(AccountText.UNIT_FAILED).assertIsDisplayed()
        button("°F").assertIsSelected()
        described("Back").performClick()
        assertTrue(compose.onAllNodesWithText("°F", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertEquals(1, backend.account.citiesRequests)
    }

    private fun text(text: String, substring: Boolean) = compose.onNodeWithText(text, substring = substring)

    // --- Forms ---

    @Test
    fun aWrongCurrentPasswordClearsOnlyThatField() {
        start()
        more("Settings")
        button("Change password").performClick()
        val reply = CompletableDeferred<WriteResult>()
        backend.onAccountWrite = { reply.await() }
        field("Current password").performTextInput("made-up")
        field("New password").performTextInput("Abcdefghi1")
        field("Confirm new password").performTextInput("Abcdefghi1")
        button("Change password").performScrollTo().performClick()
        text("Changing password…").assertIsNotEnabled()
        reply.complete(WriteResult.Failed(AccountText.WRONG_CURRENT))
        compose.waitForIdle()
        text(AccountText.WRONG_CURRENT).assertExists()
        assertEquals("", field("Current password").typed())
        assertEquals(10, field("New password").typed().length)
        backend.onAccountWrite = { WriteResult.Unknown(AccountText.PASSWORD_MAY_HAVE_CHANGED) }
        button("Change password").performScrollTo().performClick()
        text(AccountText.PASSWORD_MAY_HAVE_CHANGED).assertIsDisplayed()
        button("Try again").assertDoesNotExist()
        backend.onAccountWrite = { WriteResult.Success(AccountText.PASSWORD_CHANGED) }
        button("Change password").performScrollTo().performClick()
        text(AccountText.PASSWORD_CHANGED).assertIsDisplayed()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
    }

    @Test
    fun aNewPasswordIsHiddenUntilAsked() {
        startAtSignUp()
        text("At least 10 characters, with upper case, lower case and a digit.").assertExists()
        field("Password").performTextInput("Abcdefghi1")
        assertEquals("•".repeat(10), field("Password").typed())
        compose.onAllNodes(hasContentDescription("Show password"))[0].performScrollTo().performClick()
        assertEquals("Abcdefghi1", field("Password").typed())
        // Recent apps would keep a picture of it.
        assertTrue("the screen is private", isPrivate())
        compose.onAllNodes(hasContentDescription("Show password"))[0].performScrollTo().performClick()
        compose.onAllNodes(hasContentDescription("Hide password"))[0].performScrollTo().performClick()
        assertTrue("the other one still shows", isPrivate())
        described("Hide password").performClick()
        assertEquals("•".repeat(10), field("Password").typed())
        assertFalse(isPrivate())
        compose.onAllNodes(hasContentDescription("Show password"))[0].performScrollTo().performClick()
        described("Back").performClick()
        compose.waitForIdle()
        assertFalse("only that screen", isPrivate())
    }

    /** Recent apps show the screen itself when they open over it. The notification shade takes the window's focus as they do. */
    @Test
    fun shownPasswordsAreHiddenWhenAnotherWindowIsInUse() {
        fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        startAtSignUp()
        field("Password").performTextInput("Abcdefghi1")
        field("Confirm password").performTextInput("Abcdefghi2")
        repeat(2) { compose.onAllNodes(hasContentDescription("Show password"))[0].performScrollTo().performClick() }
        assertEquals("Abcdefghi1" to "Abcdefghi2", field("Password").typed() to field("Confirm password").typed())
        try {
            shell("cmd statusbar expand-notifications")
            compose.waitUntil(5_000) { field("Password").typed() == "•".repeat(10) }
            assertEquals("•".repeat(10), field("Confirm password").typed())
            assertTrue("still private", isPrivate())
        } finally {
            shell("cmd statusbar collapse")
        }
        compose.waitUntil(5_000) { !isPrivate() }
        // It stays hidden, and nothing that was typed is lost.
        assertEquals("•".repeat(10), field("Password").typed())
        repeat(2) { compose.onAllNodes(hasContentDescription("Show password"))[0].performScrollTo().performClick() }
        assertEquals("Abcdefghi1" to "Abcdefghi2", field("Password").typed() to field("Confirm password").typed())
        assertTrue(isPrivate())
    }

    private fun isPrivate(): Boolean {
        var on = false
        activity.onActivity { on = it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 }
        return on
    }

    @Test
    fun turningThePhoneKeepsTheAddressAndDropsThePasswords() {
        startAtSignUp()
        field("Email").performTextInput("test@example.com")
        field("Password").performTextInput("Abcdefghi1")
        field("Confirm password").performTextInput("Abcdefghi1")
        // Nothing that Android keeps of the screen has the password.
        activity.onActivity {
            val kept = Bundle().also { out -> instrumentation.callActivityOnSaveInstanceState(it, out) }
            assertTrue("the address is in there", "test@example.com" in contents(kept))
            assertFalse("Abcdefghi1" in contents(kept))
        }
        turn(landscape = true)
        assertEquals("test@example.com", field("Email").typed())
        assertEquals(listOf("", ""), listOf("Password", "Confirm password").map { field(it).typed() })
        turn(landscape = false)
        title("Create an account").assertExists()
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

    @Test
    fun signUpFailsThenAsksToCheckTheEmail() {
        startAtSignUp()
        backend.onSignUp = { SignUpResult.Done(WriteResult.Unknown(AccountText.ACCOUNT_MAY_EXIST)) }
        field("Email").performTextInput("test@example.com")
        button("Create account").performScrollTo().performClick()
        text(AccountText.ACCOUNT_MAY_EXIST).assertIsDisplayed()
        backend.onSignUp = { SignUpResult.Done(WriteResult.Success(AccountText.CHECK_EMAIL)) }
        button("Create account").performScrollTo().performClick()
        text(AccountText.CHECK_EMAIL).assertIsDisplayed()
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        button("Sign in").performClick()
        text(AccountText.CHECK_EMAIL).assertDoesNotExist()
        field("Password").assertExists()
    }

    @Test
    fun aResetSaysWhereTheLinkOpens() {
        startAtSignIn()
        button("Forgot password?").performScrollTo().performClick()
        backend.onAccountWrite = { WriteResult.Success(AccountText.RESET_SENT) }
        field("Email").performTextInput("test@example.com")
        button("Send reset link").performScrollTo().performClick()
        text(AccountText.RESET_SENT).assertIsDisplayed()
        text(AccountText.RESET_LINK).assertIsDisplayed()
        assertEquals(listOf("reset"), backend.accountWrites)
    }

    @Test
    fun anUnconfirmedAddressCanAskForAnotherEmail() {
        startAtSignIn()
        button("Resend confirmation email").assertDoesNotExist()
        backend.onSignIn = { SignInResult.Unconfirmed }
        field("Email").performTextInput("test@example.com")
        field("Password").performTextInput("made-up")
        button("Sign in").performScrollTo().performClick()
        text("Please confirm your email first.").assertIsDisplayed()
        backend.onAccountWrite = { WriteResult.Success(AccountText.RESENT) }
        button("Resend confirmation email").performScrollTo().performClick()
        text(AccountText.RESENT).assertIsDisplayed()
        assertEquals(listOf("resend"), backend.accountWrites)
    }

    // --- With a keyboard, and turning during a write ---

    private fun key(code: Int) {
        instrumentation.sendKeyDownUpSync(code)
        compose.waitForIdle()
    }

    /** Tab until [element] has the focus. */
    private fun tabTo(element: SemanticsNodeInteraction) {
        repeat(40) {
            if (element.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) == true) return
            key(KeyEvent.KEYCODE_TAB)
        }
        element.assertIsFocused()
    }

    @Test
    fun theKeyboardKeepsItsPlaceWhileTheUnitIsSaved() {
        val reply = CompletableDeferred<WriteResult>()
        backend.account.onWrite = { reply.await() }
        start()
        more("Settings")
        tabTo(button("°F"))
        key(KeyEvent.KEYCODE_ENTER)
        text("Saving…").assertIsDisplayed()
        button("°F").assertIsFocused().assertIsSelected()
        reply.complete(WriteResult.Success(AccountText.UNIT_SAVED))
        compose.waitForIdle()
        text("Saved").assertIsDisplayed()
        button("°F").assertIsFocused()
    }

    @Test
    fun aCityIsRemovedWithTheKeyboardAlone() {
        start()
        described("Show details, Oslo").performScrollTo().performClick()
        tabTo(described("Remove, Oslo"))
        key(KeyEvent.KEYCODE_ENTER)
        button("Cancel").assertIsFocused()
        key(KeyEvent.KEYCODE_ENTER)
        text("Remove Oslo?").assertDoesNotExist()
        assertTrue(backend.account.writes.isEmpty())
        tabTo(described("Remove, Oslo"))
        key(KeyEvent.KEYCODE_ENTER)
        key(KeyEvent.KEYCODE_TAB)
        key(KeyEvent.KEYCODE_ENTER)
        assertEquals(listOf<Change>(Change.Remove(Samples.oslo)), backend.account.writes)
        compose.onNode(hasText("Lisbon, Portugal") and hasClickAction()).assertIsFocused()
    }

    @Test
    fun aCityIsAddedWithTheKeyboardAlone() {
        val reply = CompletableDeferred<WriteResult>()
        backend.account.onWrite = { reply.await() }
        startSearching()
        tabTo(suggestion(paris))
        key(KeyEvent.KEYCODE_ENTER)
        suggestion(paris, ", adding").assertIsFocused()
        // Another press meanwhile sends nothing.
        key(KeyEvent.KEYCODE_ENTER)
        reply.complete(WriteResult.Failed(CityText.ADD_FAILED))
        compose.waitForIdle()
        suggestion(paris).assertIsFocused()
        assertEquals(1, backend.account.writes.size)
    }

    @Test
    fun turningThePhoneDuringAWriteLosesNothing() {
        startAtSignUp()
        val reply = CompletableDeferred<SignUpResult>()
        backend.onSignUp = { reply.await() }
        field("Email").performTextInput("test@example.com")
        button("Create account").performScrollTo().performClick()
        turn(landscape = true)
        text("Creating account…").performScrollTo().assertIsNotEnabled().performClick()
        reply.complete(SignUpResult.Done(WriteResult.Unknown(AccountText.ACCOUNT_MAY_EXIST)))
        compose.waitForIdle()
        text(AccountText.ACCOUNT_MAY_EXIST).assertIsDisplayed()
        turn(landscape = false)
        text(AccountText.ACCOUNT_MAY_EXIST).assertExists()
        assertEquals("test@example.com", field("Email").typed())
        assertEquals(listOf("sign up"), backend.accountWrites)
    }

    @Test
    fun aWrongCurrentPasswordTakesTheKeyboardBackToItsField() {
        backend.onAccountWrite = { WriteResult.Failed(AccountText.WRONG_CURRENT) }
        start()
        more("Settings")
        button("Change password").performClick()
        tabTo(button("Change password"))
        key(KeyEvent.KEYCODE_ENTER)
        text(AccountText.WRONG_CURRENT).assertExists()
        field("Current password").assertIsFocused()
    }

    /** On touch the keyboard makes room for the message. With a hardware keyboard the password is next. */
    @Test
    fun wrongSignInDetailsFocusThePasswordOnlyForAHardwareKeyboard() {
        backend.onSignIn = { SignInResult.WrongDetails }
        startAtSignIn()
        field("Email").performTextInput("test@example.com")
        field("Password").performTextInput("made-up")
        button("Sign in").performClick()
        text("Email or password is incorrect.").assertIsDisplayed()
        field("Password").assertIsNotFocused()
        field("Password").performTextInput("made-up")
        val reply = CompletableDeferred<SignInResult>()
        backend.onSignIn = { reply.await() }
        tabTo(button("Sign in"))
        key(KeyEvent.KEYCODE_ENTER)
        button("Signing in…").assertExists()
        reply.complete(SignInResult.WrongDetails)
        compose.waitForIdle()
        field("Password").assertIsFocused()
    }

    // --- Messages that were seen ---

    private fun keyboardIsUp(): Boolean {
        var up = false
        activity.onActivity { up = ViewCompat.getRootWindowInsets(it.window.decorView)!!.isVisible(WindowInsetsCompat.Type.ime()) }
        return up
    }

    /** On a turned phone the keyboard leaves no room for a notice. The screen's own message is seen all the same. */
    @Test
    fun aMessageSeenAboveTheKeyboardIsNotRepeated() {
        backend.onSignIn = { SignInResult.Unconfirmed }
        backend.onAccountWrite = { WriteResult.Failed(AccountText.NETWORK) }
        startAtSignIn()
        turn(landscape = true)
        field("Email").performScrollTo().performTextInput("test@example.com")
        field("Password").performScrollTo().performTextInput("made-up")
        button("Sign in").performScrollTo().performClick()
        field("Password").performScrollTo().performClick()
        compose.waitUntil("the keyboard is up", 5_000) { keyboardIsUp() }
        button("Resend confirmation email").performScrollTo().performClick()
        text(AccountText.NETWORK).assertExists()
        assertTrue(keyboardIsUp())
        button("Forgot password?").performScrollTo().performClick()
        compose.waitUntil("the keyboard is down", 5_000) { !keyboardIsUp() }
        compose.waitForIdle()
        title("Forgot password").assertExists()
        text(AccountText.NETWORK).assertDoesNotExist()
    }

    @Test
    fun comingBackDoesNotJumpToAnOpenOutcome() {
        val cities = Samples.cities.take(1) + (1L..4L).map { Samples.cities[0].copy(city = Samples.oslo.copy(id = it, name = "City $it")) }
        backend.account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, cities)) }
        backend.account.onWrite = { WriteResult.Unknown(CityText.CHECKING) }
        backend.account.onCheck = { WriteResult.Unknown(CityText.CHECK_FAILED) }
        start()
        askToRemove("City 2")
        confirm()
        text(CityText.CHECK_FAILED).assertIsDisplayed()
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -100_000f) }
        compose.onNode(hasText("Oslo, Oslo, Norway") and hasClickAction()).performClick()
        described("Back").performClick()
        compose.waitForIdle()
        title("Your cities").assertIsDisplayed()
        text(CityText.CHECK_FAILED).assertExists()
        assertEquals(0f, compose.onNode(hasScrollAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value(), 0f)
    }

    // --- Demo ---

    @Test
    fun theDemoHasOnlyTheUnit() {
        start(signedIn = false)
        button("Explore a demo account").performScrollTo().performClick()
        compose.waitForIdle()
        button("Search for a city").assertDoesNotExist()
        described("Show details, Oslo").performScrollTo().performClick()
        described("Remove, Oslo").assertDoesNotExist()
        described("More options").performClick()
        text("Settings").assertDoesNotExist()
        button("About").performClick()
        described("Back").performClick()
        button("°F").performScrollTo().performClick()
        button("°F").assertIsSelected()
        compose.onNode(hasText("Oslo, Oslo, Norway") and hasClickAction()).performScrollTo().performClick()
        button("°F").assertIsSelected()
        assertTrue(backend.account.writes.isEmpty() && backend.accountWrites.isEmpty())
    }

    @Test
    fun aDemoAfterSettingsHasNoAccountScreen() {
        start()
        more("Settings")
        activity.recreate()
        title("Settings").assertIsDisplayed()
        described("Back").performClick()
        more("Sign out")
        button("Explore a demo account").performScrollTo().performClick()
        compose.waitForIdle()
        title("Your cities").assertIsDisplayed()
        activity.recreate()
        title("Your cities").assertIsDisplayed()
        title("Settings").assertDoesNotExist()
    }

    // --- For a screen reader ---

    @Test
    fun theNewScreensNameTheirControls() {
        startSearching()
        assertAllNamed("Search")
        described("Back").performClick()
        askToRemove("Oslo")
        assertAllNamed("Remove")
        button("Cancel").performClick()
        more("Settings")
        assertAllNamed("Settings")
        button("Change password").performClick()
        assertAllNamed("Change password")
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
