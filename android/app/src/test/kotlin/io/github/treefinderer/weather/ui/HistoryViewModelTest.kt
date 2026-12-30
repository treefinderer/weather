package io.github.treefinderer.weather.ui

import androidx.lifecycle.SavedStateHandle
import io.github.treefinderer.weather.FakeBackend
import io.github.treefinderer.weather.Samples
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private var now = Instant.parse("2026-12-29T10:30:00Z")
    private val today = LocalDate.of(2026, 12, 29)
    private val backend = FakeBackend().apply { hasSession = true }
    private val requests get() = backend.account.historyRequests

    @Before
    fun setMain() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMain() = Dispatchers.resetMain()

    private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher, testBody = body)

    private fun TestScope.app() = AppViewModel(backend, SavedStateHandle()) { now }.also { advanceUntilIdle() }

    private fun TestScope.history(app: AppViewModel = app(), saved: SavedStateHandle = SavedStateHandle()) =
        HistoryViewModel(app, Samples.oslo.id, saved).also { advanceUntilIdle() }

    @Test
    fun `opens on 30 days and Average, with the newest date open`() = test {
        val ui = history().ui.value
        assertEquals(listOf(Period.MONTH, SourceChoice.AVERAGE, HistoryStatus.READY), listOf(ui.period, ui.source, ui.status))
        assertEquals(today.minusDays(29) to today, requests.single().let { it.from to it.to })
        assertEquals(setOf(today), ui.openDates)
    }

    @Test
    fun `a late reply for an earlier period is ignored`() = test {
        val history = history()
        // This reply can't be cancelled, as if it were already on its way.
        backend.account.onHistory = { request ->
            if (request.from == today.minusDays(89)) withContext(NonCancellable) { delay(5_000) }
            Loaded.Success(Samples.readings(request.from, request.to))
        }
        history.setPeriod(Period.QUARTER)
        assertEquals(HistoryStatus.LOADING, history.ui.value.status)
        assertNull("no old numbers under a new period", history.ui.value.content)
        testScheduler.advanceTimeBy(100)
        history.setPeriod(Period.WEEK)
        testScheduler.advanceTimeBy(100)
        assertEquals(7, history.ui.value.content?.table?.size)
        advanceUntilIdle()
        assertEquals(7, history.ui.value.content?.table?.size)
        assertEquals(Period.WEEK, history.ui.value.period)
    }

    @Test
    fun `a source redraws without a request and goes back to the first page`() = test {
        val history = history()
        history.setPeriod(Period.QUARTER)
        advanceUntilIdle()
        history.setPage(2)
        assertEquals(setOf(LocalDate.of(2026, 10, 28)), history.ui.value.openDates)
        history.selectChartDate(today)
        val before = requests.size
        history.setSource(SourceChoice.MET_NORWAY)
        val ui = history.ui.value
        assertEquals(before, requests.size)
        assertEquals(0, ui.page)
        assertNull(ui.chartDate)
        assertEquals("Partly cloudy", ui.content!!.table.first().day.conditions)
        assertEquals(setOf(today), ui.openDates)
    }

    @Test
    fun `a failure recovers with Try again`() = test {
        val works = backend.account.onHistory
        backend.account.onHistory = { Loaded.Failed }
        val history = history()
        assertEquals(HistoryStatus.FAILED, history.ui.value.status)
        backend.account.onHistory = works
        history.tryAgain()
        advanceUntilIdle()
        assertEquals(HistoryStatus.READY, history.ui.value.status)
    }

    @Test
    fun `a failed refresh keeps everything, and a refresh that works keeps the page`() = test {
        val history = history()
        history.setPeriod(Period.QUARTER)
        advanceUntilIdle()
        history.setPage(1)
        val works = backend.account.onHistory
        backend.account.onHistory = { Loaded.Failed }
        history.refresh()
        assertTrue(history.ui.value.refreshing)
        advanceUntilIdle()
        assertTrue(history.ui.value.refreshFailed)
        assertEquals(90, history.ui.value.content?.table?.size)
        backend.account.onHistory = works
        history.refresh()
        advanceUntilIdle()
        assertFalse(history.ui.value.refreshFailed)
        assertEquals(1, history.ui.value.page)
    }

    @Test
    fun `a refresh reads the unit and the city list again`() = test {
        val history = history()
        backend.account.onCities = { Loaded.Success(CityList(TemperatureUnit.F, Samples.cities)) }
        history.refresh()
        advanceUntilIdle()
        assertTrue(history.ui.value.content!!.tiles.all { it.value.endsWith("°F") })
        backend.account.onCities = { Loaded.Success(CityList(TemperatureUnit.F, Samples.cities.drop(1))) }
        history.refresh()
        advanceUntilIdle()
        assertEquals(HistoryStatus.GONE, history.ui.value.status)
    }

    @Test
    fun `a demo city that is gone says so`() = test {
        backend.account.onHistory = { Loaded.Gone }
        assertEquals(HistoryStatus.GONE, history().ui.value.status)
    }

    @Test
    fun `a session that ends drops the data`() = test {
        val app = app()
        val history = history(app)
        backend.account.onHistory = { Loaded.SessionEnded }
        history.refresh()
        advanceUntilIdle()
        assertEquals(Session.SignedOut, app.session.value)
        assertEquals("Please sign in again.", app.signIn.value.errorText)
        assertNull(history.ui.value.content)
    }

    @Test
    fun `after a restart it waits for the list and restores the period, source and page`() = test {
        val saved = SavedStateHandle(mapOf("period" to "QUARTER", "source" to "OPEN_METEO", "page" to 2))
        backend.account.onCities = { delay(1_000); Loaded.Success(CityList(TemperatureUnit.C, Samples.cities)) }
        val app = AppViewModel(backend, SavedStateHandle()) { now }
        testScheduler.advanceTimeBy(100)
        val history = history(app, saved)
        val ui = history.ui.value
        assertEquals(HistoryStatus.READY, ui.status)
        assertEquals(listOf(Period.QUARTER, SourceChoice.OPEN_METEO, 2), listOf(ui.period, ui.source, ui.page))
        assertEquals(1, backend.account.citiesRequests)
    }

    @Test
    fun `coming back reloads only after more than an hour`() = test {
        val history = history()
        now = now.plusSeconds(3600)
        history.shown()
        advanceUntilIdle()
        assertEquals(1, requests.size)
        now = now.plusSeconds(1)
        history.shown()
        advanceUntilIdle()
        assertEquals(2, requests.size)
    }
}
