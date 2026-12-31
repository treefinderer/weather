package io.github.treefinderer.weather.ui

import androidx.lifecycle.SavedStateHandle
import io.github.treefinderer.weather.FakeBackend
import io.github.treefinderer.weather.FakeMemory
import io.github.treefinderer.weather.FakePostcardFiles
import io.github.treefinderer.weather.FakeSections
import io.github.treefinderer.weather.Samples
import io.github.treefinderer.weather.calc.CityText
import io.github.treefinderer.weather.data.Change
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.data.SignInResult
import io.github.treefinderer.weather.data.SignUpResult
import io.github.treefinderer.weather.data.WriteResult
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.Place
import io.github.treefinderer.weather.model.TemperatureUnit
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

/** Adding, removing, the unit and the account's forms, as the screens see them (spec 0029, phase 4). */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountTasksTest {
    private val dispatcher = StandardTestDispatcher()
    private val backend = FakeBackend()
    private val account = backend.account
    private val bergen = Place(3161732, "Bergen", "Vestland", "Norway", 60.39, 5.32, "Europe/Oslo")
    private val remove = TaskId.Remove(Samples.oslo.id)

    @Before
    fun setMain() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMain() = Dispatchers.resetMain()

    private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher, testBody = body)

    private fun TestScope.app(signedIn: Boolean = true): AppViewModel {
        backend.hasSession = signedIn
        return AppViewModel(backend, SavedStateHandle(), FakeSections(), FakeMemory(), FakePostcardFiles()).also { advanceUntilIdle() }
    }

    private fun AppViewModel.task(id: TaskId) = tasks.all.value[id]
    private fun AppViewModel.message(id: TaskId) = task(id)?.message
    private val AppViewModel.names get() = cities.value.list!!.cities.map { it.city.name }

    @Test
    fun `adding and removing change the list without loading it again, and a double tap sends one`() = test {
        val app = app()
        account.onWrite = { WriteResult.Success(CityText.added("Bergen")) }
        repeat(2) { app.add(bergen) }
        assertTrue(app.task(TaskId.Add)!!.busy)
        advanceUntilIdle()
        assertEquals(listOf("Oslo", "Lisbon", "Bergen"), app.names)
        assertEquals(Message("Added Bergen.", Tone.OK), app.message(TaskId.Add))
        repeat(2) { app.remove(Samples.oslo) }
        advanceUntilIdle()
        assertEquals(listOf("Lisbon", "Bergen"), app.names)
        assertEquals(listOf(Change.Add(bergen), Change.Remove(Samples.oslo)), account.writes)
        assertEquals(1, account.citiesRequests)
    }

    @Test
    fun `a failure changes nothing, and the next try is sent`() = test {
        val app = app()
        account.onWrite = { WriteResult.Failed(CityText.REMOVE_FAILED) }
        app.remove(Samples.oslo)
        advanceUntilIdle()
        assertEquals(Message(CityText.REMOVE_FAILED, Tone.ERROR), app.message(remove))
        assertEquals(listOf("Oslo", "Lisbon"), app.names)
        app.remove(Samples.oslo)
        advanceUntilIdle()
        assertEquals(2, account.writes.size)
    }

    @Test
    fun `an open outcome is checked before anything is sent again`() = test {
        val app = app()
        val answer = CompletableDeferred<WriteResult>()
        account.onWrite = { WriteResult.Unknown("lost") }
        account.onCheck = { answer.await() }
        app.setUnit(TemperatureUnit.F)
        advanceUntilIdle()
        assertEquals(Message(CityText.CHECKING, Tone.CHECKING), app.message(TaskId.SetUnit))
        assertTrue(app.task(TaskId.SetUnit)!!.busy)
        answer.complete(WriteResult.Unknown(CityText.CHECK_FAILED))
        advanceUntilIdle()
        assertEquals(Message(CityText.CHECK_FAILED, Tone.CHECK_FAILED), app.message(TaskId.SetUnit))

        // Neither Try again nor another press sends it.
        account.onCheck = { WriteResult.Unknown(CityText.CHECK_FAILED) }
        app.tasks.check(TaskId.SetUnit)
        advanceUntilIdle()
        app.setUnit(TemperatureUnit.F)
        advanceUntilIdle()
        assertEquals(1, account.writes.size)
        assertEquals(3, account.checks.size)

        account.onCheck = { WriteResult.Success("Saved") }
        app.tasks.check(TaskId.SetUnit)
        advanceUntilIdle()
        assertEquals(TemperatureUnit.F, app.cities.value.list!!.unit)
        assertEquals(Message("Saved", Tone.OK), app.message(TaskId.SetUnit))
    }

    @Test
    fun `a list that shows the change closes an open outcome`() = test {
        val app = app()
        account.onWrite = { WriteResult.Unknown("lost") }
        account.onCheck = { WriteResult.Unknown(CityText.CHECK_FAILED) }
        app.remove(Samples.oslo)
        advanceUntilIdle()
        app.loadCities()
        advanceUntilIdle()
        assertTrue("still in the list", app.task(remove)!!.unresolved)
        account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, Samples.cities.drop(1))) }
        app.loadCities()
        advanceUntilIdle()
        assertNull(app.task(remove))
    }

    @Test
    fun `a list without the saved unit tells nothing about it`() = test {
        account.onCities = { Loaded.Success(CityList(TemperatureUnit.F, Samples.cities)) }
        val app = app()
        account.onWrite = { WriteResult.Unknown("lost") }
        account.onCheck = { WriteResult.Unknown(CityText.CHECK_FAILED) }
        app.setUnit(TemperatureUnit.C)
        advanceUntilIdle()
        account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, Samples.cities, unitRead = false)) }
        app.loadCities()
        advanceUntilIdle()
        assertTrue(app.task(TaskId.SetUnit)!!.unresolved)
        assertEquals("the last known one stays", TemperatureUnit.F, app.cities.value.list!!.unit)
        account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, Samples.cities)) }
        app.loadCities()
        advanceUntilIdle()
        assertNull(app.task(TaskId.SetUnit))
        assertEquals(TemperatureUnit.C, app.cities.value.list!!.unit)
    }

    @Test
    fun `a unit that was never read can be set to the one on show`() = test {
        account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, Samples.cities, unitRead = false)) }
        val app = app()
        repeat(2) {
            app.setUnit(TemperatureUnit.C)
            advanceUntilIdle()
        }
        assertEquals(listOf<Change>(Change.SetUnit(TemperatureUnit.C)), account.writes)
    }

    @Test
    fun `another session starts without the last one's open and running changes`() = test {
        val app = app()
        account.onWrite = { WriteResult.Unknown("lost") }
        account.onCheck = { WriteResult.Unknown(CityText.CHECK_FAILED) }
        app.remove(Samples.oslo)
        advanceUntilIdle()
        val answer = CompletableDeferred<WriteResult>()
        account.onWrite = { answer.await() }
        app.add(bergen)
        advanceUntilIdle()
        app.signOut()
        assertTrue(app.tasks.all.value.isEmpty())
        app.signIn("test@example.com", "made-up")
        advanceUntilIdle()
        answer.complete(WriteResult.Success("late"))
        advanceUntilIdle()
        val checks = account.checks.size
        app.tasks.check(remove)
        advanceUntilIdle()
        assertEquals(checks, account.checks.size)
        assertTrue(app.tasks.all.value.isEmpty())
        assertEquals(listOf("Oslo", "Lisbon"), app.names)
    }

    @Test
    fun `a list on its way doesn't undo a change`() = test {
        val app = app()
        val answer = CompletableDeferred<Unit>()
        account.onCities = { answer.await(); Loaded.Success(CityList(TemperatureUnit.C, Samples.cities)) }
        app.loadCities()
        advanceUntilIdle()
        app.add(bergen)
        app.remove(Samples.oslo)
        app.setUnit(TemperatureUnit.F)
        advanceUntilIdle()
        answer.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("Lisbon", "Bergen"), app.names)
        assertEquals(TemperatureUnit.F, app.cities.value.list!!.unit)
    }

    @Test
    fun `an ended session goes to Sign in`() = test {
        val app = app()
        account.onWrite = { WriteResult.SessionEnded }
        app.add(bergen)
        advanceUntilIdle()
        assertEquals(Session.SignedOut, app.session.value)
        assertEquals(SignInError.SESSION_ENDED, app.signIn.value.error)
        assertTrue(app.tasks.all.value.isEmpty())
    }

    @Test
    fun `the demo changes only what it shows`() = test {
        val app = app(signedIn = false)
        app.openDemo()
        advanceUntilIdle()
        app.add(bergen)
        app.remove(Samples.oslo)
        app.changePassword("a", "b", "b")
        app.setUnit(TemperatureUnit.F)
        advanceUntilIdle()
        assertEquals(listOf("Oslo", "Lisbon"), app.names)
        assertEquals(TemperatureUnit.F, app.cities.value.list!!.unit)
        app.loadCities()
        advanceUntilIdle()
        assertEquals("also after a refresh", TemperatureUnit.F, app.cities.value.list!!.unit)
        assertTrue(account.writes.isEmpty() && backend.accountWrites.isEmpty())
        app.exitDemo()
        app.openDemo()
        advanceUntilIdle()
        assertEquals(TemperatureUnit.C, app.cities.value.list!!.unit)
    }

    @Test
    fun `sign-up shows its message or opens the account, and holds up other ways in`() = test {
        val app = app(signedIn = false)
        val answer = CompletableDeferred<SignUpResult>()
        backend.onSignUp = { answer.await() }
        repeat(2) { app.signUp("test@example.com", "Abcdefghi1", "Abcdefghi1") }
        app.openDemo()
        app.signIn("test@example.com", "made-up")
        advanceUntilIdle()
        assertEquals(listOf("sign up"), backend.accountWrites)
        assertEquals(0, backend.signInRequests + backend.demo.citiesRequests)
        answer.complete(SignUpResult.Done(WriteResult.Success("Check your email")))
        advanceUntilIdle()
        assertEquals(Message("Check your email", Tone.OK), app.message(TaskId.SignUp))
        assertFalse(app.signIn.value.busy)

        // An open outcome of a form can't be checked.
        backend.onSignUp = { SignUpResult.Done(WriteResult.Unknown("It may exist")) }
        app.signUp("test@example.com", "Abcdefghi1", "Abcdefghi1")
        advanceUntilIdle()
        assertEquals(Message("It may exist", Tone.ERROR), app.message(TaskId.SignUp))

        backend.onSignUp = { SignUpResult.SignedIn }
        app.signUp("test@example.com", "Abcdefghi1", "Abcdefghi1")
        advanceUntilIdle()
        assertEquals(false, (app.session.value as Session.Open).demo)
        assertEquals(listOf("Oslo", "Lisbon"), app.names)
    }

    @Test
    fun `a new try to sign in drops the reply to Resend`() = test {
        val app = app(signedIn = false)
        backend.onSignIn = { SignInResult.Unconfirmed }
        app.resendConfirmation("test@example.com")
        advanceUntilIdle()
        assertEquals(Tone.OK, app.message(TaskId.Resend)?.tone)
        app.signIn("test@example.com", "made-up")
        advanceUntilIdle()
        assertNull(app.task(TaskId.Resend))
        assertEquals(SignInError.UNCONFIRMED, app.signIn.value.error)
    }

    @Test
    fun `news shows once, on the screen that is open, and an open outcome stays on its own`() = test {
        val app = app()
        app.add(bergen)
        advanceUntilIdle()
        fun shows(screen: String, own: Boolean) = app.task(TaskId.Add)?.messageOn(screen, own) != null
        app.tasks.shownOn("history")
        assertTrue(shows("history", false))
        assertFalse(shows("search", true))
        app.tasks.shownOn("cities")
        assertNull(app.task(TaskId.Add))

        account.onWrite = { WriteResult.Unknown("lost") }
        account.onCheck = { WriteResult.Unknown(CityText.CHECK_FAILED) }
        app.add(bergen.copy(id = 1))
        advanceUntilIdle()
        app.tasks.shownOn("history")
        app.tasks.dismiss(TaskId.Add)
        assertFalse(shows("history", false))
        assertTrue(shows("search", true))
        app.tasks.shownOn("search")
        app.tasks.shownOn("about")
        assertFalse(shows("about", false))
        assertTrue(shows("cities", true))
    }

    @Test
    fun `an add, a removal and the unit can be on their way together, and none undoes another`() = test {
        val app = app()
        val replies = mutableMapOf<TaskId, CompletableDeferred<WriteResult>>()
        account.onWrite = { replies.getOrPut(it.task) { CompletableDeferred() }.await() }
        app.add(bergen)
        app.remove(Samples.oslo)
        app.setUnit(TemperatureUnit.F)
        advanceUntilIdle()
        assertEquals(3, account.writes.size)
        listOf(TaskId.SetUnit, remove, TaskId.Add).forEach {
            replies.getValue(it).complete(WriteResult.Success("Done"))
            advanceUntilIdle()
        }
        assertEquals(listOf("Lisbon", "Bergen"), app.names)
        assertEquals(TemperatureUnit.F, app.cities.value.list!!.unit)
        assertTrue(app.tasks.all.value.values.none { it.busy })
    }

    @Test
    fun `a check that finds nothing changed frees the next try`() = test {
        val app = app()
        account.onWrite = { WriteResult.Unknown("lost") }
        account.onCheck = { WriteResult.Unknown(CityText.CHECK_FAILED) }
        app.remove(Samples.oslo)
        advanceUntilIdle()
        account.onCheck = { WriteResult.Failed(CityText.REMOVE_FAILED) }
        app.tasks.check(remove)
        advanceUntilIdle()
        assertEquals(Message(CityText.REMOVE_FAILED, Tone.ERROR), app.message(remove))
        assertEquals(listOf("Oslo", "Lisbon"), app.names)
        assertEquals(1, account.writes.size)
        account.onWrite = { WriteResult.Success(CityText.removed("Oslo")) }
        app.remove(Samples.oslo)
        advanceUntilIdle()
        assertEquals(2, account.writes.size)
        assertEquals(listOf("Lisbon"), app.names)
    }
}
