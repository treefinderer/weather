package io.github.treefinderer.weather.ui

import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.SavedStateHandle
import io.github.treefinderer.weather.FakeBackend
import io.github.treefinderer.weather.FakeMemory
import io.github.treefinderer.weather.FakePostcardFiles
import io.github.treefinderer.weather.FakeSections
import io.github.treefinderer.weather.Samples
import io.github.treefinderer.weather.calc.CityText
import io.github.treefinderer.weather.calc.EmailText
import io.github.treefinderer.weather.data.Change
import io.github.treefinderer.weather.data.ChatReply
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.data.WriteResult
import io.github.treefinderer.weather.model.AlertRule
import io.github.treefinderer.weather.model.EmailAccount
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The email screen's form and list, and the chat across sessions (spec 0029, phase 6). */
@OptIn(ExperimentalCoroutinesApi::class)
class EmailViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val backend = FakeBackend()
    private val account = backend.account
    private val range = Samples.email.alerts[0].range

    @Before
    fun setMain() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMain() = Dispatchers.resetMain()

    private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher, testBody = body)

    private fun TestScope.app(signedIn: Boolean = true): AppViewModel {
        backend.hasSession = signedIn
        return AppViewModel(backend, SavedStateHandle(), FakeSections(), FakeMemory(), FakePostcardFiles()).also { advanceUntilIdle() }
    }

    private fun TestScope.email(app: AppViewModel) = EmailViewModel(app) { "Europe/Paris" }.also { advanceUntilIdle() }
    private val EmailViewModel.ready get() = ui.value as EmailUi.Ready
    private fun AppViewModel.message(id: TaskId) = tasks.all.value[id]?.message

    @Test
    fun `saving sends the form once, and it is then the saved one`() = test {
        val app = app()
        val email = email(app)
        assertFalse(email.ready.unsaved)
        account.onWrite = { WriteResult.Success(EmailText.SAVED) }
        email.edit { copy(sendHour = 9, cityIds = setOf(Samples.lisbon.id)) }
        assertTrue(email.ready.unsaved)
        repeat(2) { email.save() }
        email.edit { copy(sendHour = 11) }
        advanceUntilIdle()
        assertEquals(listOf(Change.SaveEmail(Samples.email.settings!!.copy(sendHour = 9, cityIds = listOf(Samples.lisbon.id)))), account.writes)
        assertFalse(email.ready.unsaved)
        assertEquals(9, email.ready.form.sendHour)
        assertEquals(Message(EmailText.SAVED, Tone.OK), app.message(TaskId.SaveEmail))
        assertEquals("the city list stays", 1, account.citiesRequests)
    }

    @Test
    fun `a digest without a city isn't sent, and a failed save keeps the form`() = test {
        val app = app()
        val email = email(app)
        email.edit { copy(cityIds = emptySet()) }
        email.save()
        advanceUntilIdle()
        assertEquals(EmailText.CHOOSE_CITY, email.ready.citiesError?.text)
        assertEquals(0, account.writes.size)
        email.edit { copy(daily = false) }
        account.onWrite = { WriteResult.Failed(EmailText.SAVE_FAILED) }
        email.save()
        advanceUntilIdle()
        assertNull(email.ready.citiesError)
        assertTrue(email.ready.unsaved)
        assertEquals(Message(EmailText.SAVE_FAILED, Tone.ERROR), app.message(TaskId.SaveEmail))
    }

    @Test
    fun `an open outcome locks the form until it is known`() = test {
        val app = app()
        val email = email(app)
        account.onWrite = { WriteResult.Unknown("lost") }
        account.onCheck = { WriteResult.Unknown(CityText.CHECK_FAILED) }
        email.edit { copy(sendHour = 9) }
        email.save()
        advanceUntilIdle()
        email.edit { copy(sendHour = 10) }
        email.save()
        advanceUntilIdle()
        assertEquals(9, email.ready.form.sendHour)
        assertEquals(1, account.writes.size)
        account.onCheck = { WriteResult.Success(EmailText.SAVED) }
        app.tasks.check(TaskId.SaveEmail)
        advanceUntilIdle()
        assertFalse(email.ready.unsaved)
    }

    @Test
    fun `alerts come and go in the list, and what is typed stays`() = test {
        val app = app()
        val email = email(app)
        email.edit { copy(sendHour = 9) }
        val made = AlertRule(8, range)
        account.onWrite = { if (it is Change.AddAlert) WriteResult.Success(EmailText.ADDED, made) else WriteResult.Success("") }
        repeat(2) { email.add(range) }
        advanceUntilIdle()
        assertEquals(listOf(1L, 2L, 8L), email.ready.account.alerts.map { it.id })
        assertEquals(listOf<Change>(Change.AddAlert(range, setOf(1, 2))), account.writes)
        email.delete(1)
        advanceUntilIdle()
        assertEquals(listOf(2L, 8L), email.ready.account.alerts.map { it.id })
        assertNull("the list says it", app.tasks.all.value[TaskId.DeleteAlert(1)])
        assertEquals(9, email.ready.form.sendHour)
    }

    @Test
    fun `opening the screen again tells what an open outcome was`() = test {
        val app = app()
        val email = email(app)
        account.onWrite = { WriteResult.Unknown("lost") }
        account.onCheck = { WriteResult.Unknown(CityText.CHECK_FAILED) }
        email.add(range)
        email.delete(2)
        email.delete(1)
        advanceUntilIdle()
        account.onEmail = { Loaded.Success(Samples.email.copy(alerts = listOf(Samples.email.alerts[0], AlertRule(9, range)))) }
        val again = email(app)
        assertEquals(2, again.ready.account.alerts.size)
        assertNull(app.tasks.all.value[TaskId.AddAlert])
        assertNull(app.tasks.all.value[TaskId.DeleteAlert(2)])
        assertEquals(Message(EmailText.DELETE_FAILED, Tone.ERROR), app.message(TaskId.DeleteAlert(1)))
        assertFalse(app.tasks.all.value.getValue(TaskId.DeleteAlert(1)).unresolved)
    }

    @Test
    fun `a deletion during a load isn't undone by its older reply`() = test {
        val app = app()
        account.onWrite = { WriteResult.Success("") }
        val reply = CompletableDeferred<Loaded<EmailAccount>>()
        account.onEmail = { reply.await() }
        val email = email(app)
        email.delete(1)
        advanceUntilIdle()
        reply.complete(Loaded.Success(Samples.email))
        advanceUntilIdle()
        assertEquals(listOf(2L), email.ready.account.alerts.map { it.id })
    }

    @Test
    fun `a save that fails after its screen was left has its values again`() = test {
        val app = app()
        val reply = CompletableDeferred<WriteResult>()
        account.onWrite = { reply.await() }
        email(app).run { edit { copy(sendHour = 9) }; save() }
        val during = email(app)
        assertEquals(9 to true, during.ready.form.sendHour to during.ready.unsaved)
        reply.complete(WriteResult.Failed(EmailText.SAVE_FAILED))
        advanceUntilIdle()
        val after = email(app)
        assertEquals(9 to true, after.ready.form.sendHour to after.ready.unsaved)
        assertEquals(Message(EmailText.SAVE_FAILED, Tone.ERROR), app.message(TaskId.SaveEmail))
        // Once saved, or dropped by the user, the stored ones are shown.
        account.onWrite = { WriteResult.Success(EmailText.SAVED) }
        after.save()
        advanceUntilIdle()
        assertNull(app.unsavedEmail)
        account.onWrite = { WriteResult.Failed(EmailText.SAVE_FAILED) }
        after.edit { copy(sendHour = 11) }
        after.save()
        advanceUntilIdle()
        after.discard()
        assertEquals(7, email(app).ready.form.sendHour)
        after.save()
        app.signOut()
        assertNull("not for the next account", app.unsavedEmail)
    }

    @Test
    fun `failed, not allowed and ended`() = test {
        val app = app()
        account.onEmail = { Loaded.Failed }
        val email = email(app)
        assertEquals(EmailUi.Failed, email.ui.value)
        account.onEmail = { Loaded.Success(Samples.email.copy(allowed = false)) }
        email.load()
        advanceUntilIdle()
        assertEquals(EmailUi.NotAllowed, email.ui.value)
        account.onEmail = { Loaded.SessionEnded }
        email.load()
        advanceUntilIdle()
        assertTrue(app.session.value is Session.SignedOut)
    }

    @Test
    fun `an unknown stored time zone gives way to the phone's`() = test {
        val app = app()
        account.onEmail = { Loaded.Success(Samples.email.copy(settings = Samples.email.settings!!.copy(timezone = "Mars/Base"))) }
        val email = email(app)
        assertEquals("Europe/Paris" to "Mars/Base", email.ready.form.timezone to email.ready.account.settings!!.timezone)
        account.onWrite = { WriteResult.Success(EmailText.SAVED) }
        email.save()
        advanceUntilIdle()
        assertEquals("Europe/Paris", email.ready.account.settings!!.timezone)
    }

    @Test
    fun `the conversation ends with the session, both ways, and the demo leaves it`() = test {
        val app = app(signedIn = false)
        app.chat.shown()
        app.chat.type(TextFieldValue("As a visitor"))
        app.chat.send()
        advanceUntilIdle()
        assertEquals(3, app.chat.ui.value.messages.size)
        app.signIn("test@example.com", "Abcdefghi1")
        advanceUntilIdle()
        assertEquals(1, app.chat.ui.value.messages.size)
        app.chat.shown()
        app.chat.type(TextFieldValue("As a user"))
        app.chat.send()
        advanceUntilIdle()
        assertEquals(listOf(false, false, true, true), backend.assistant.signedIn)
        assertEquals("nothing from before goes along", 1, backend.assistant.asked.last().size)
        app.signOut()
        advanceUntilIdle()
        assertEquals(1, app.chat.ui.value.messages.size)
    }

    @Test
    fun `a session that ends in the chat signs out`() = test {
        val app = app()
        backend.assistant.onAsk = { ChatReply.SessionEnded }
        app.chat.type(TextFieldValue("Hello"))
        app.chat.send()
        advanceUntilIdle()
        assertTrue(app.session.value is Session.SignedOut)
        assertEquals(1, app.chat.ui.value.messages.size)
    }

    @Test
    fun `a late count doesn't replace the one that came with an answer`() = test {
        val app = app()
        val count = CompletableDeferred<ChatReply>()
        backend.assistant.onCount = { count.await() }
        app.chat.shown()
        app.chat.type(TextFieldValue("Hello"))
        app.chat.send()
        advanceUntilIdle()
        assertEquals(4, app.chat.ui.value.left)
        count.complete(ChatReply.Left(5, null))
        advanceUntilIdle()
        assertEquals(4, app.chat.ui.value.left)
        assertEquals(1, backend.assistant.counts)
    }
}
