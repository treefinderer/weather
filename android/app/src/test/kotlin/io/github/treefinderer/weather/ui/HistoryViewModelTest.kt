package io.github.treefinderer.weather.ui

import androidx.lifecycle.SavedStateHandle
import io.github.treefinderer.weather.FakeBackend
import io.github.treefinderer.weather.FakeSections
import io.github.treefinderer.weather.Samples
import io.github.treefinderer.weather.calc.SectionId
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.SeaReading
import io.github.treefinderer.weather.model.AirReading
import io.github.treefinderer.weather.model.AirPeriod
import io.github.treefinderer.weather.model.DailySunshine
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.model.Weather
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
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
import org.junit.Assert.assertNotNull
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
    private val sections = FakeSections()
    private val requests get() = backend.account.historyRequests

    @Before
    fun setMain() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMain() = Dispatchers.resetMain()

    private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher, testBody = body)

    private fun TestScope.app() = AppViewModel(backend, SavedStateHandle(), sections) { now }.also { advanceUntilIdle() }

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
        history.selectChartDate(SectionId.TEMPERATURE, today)
        history.selectChartDate(SectionId.WIND, today.minusDays(3))
        val before = requests.size
        history.setSource(SourceChoice.MET_NORWAY)
        val ui = history.ui.value
        assertEquals(before, requests.size)
        assertEquals(0, ui.page)
        assertTrue(ui.chartDates.isEmpty())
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
        val app = AppViewModel(backend, SavedStateHandle(), sections) { now }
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

    // --- Optional parts (spec 0029) ---

    private val HistoryUi.weather get() = content!!.sections.associateBy { it.id }

    @Test
    fun `the readings show first, and each part when it arrives`() = test {
        val all = Samples.weather(today.minusDays(29), today)
        backend.account.onWeather = {
            flow {
                delay(1_000)
                emit(Weather(sunshine = all.sunshine))
                delay(1_000)
                emit(all)
            }
        }
        val app = app()
        val history = HistoryViewModel(app, Samples.oslo.id, SavedStateHandle())
        testScheduler.advanceTimeBy(500)
        var ui = history.ui.value
        assertEquals(HistoryStatus.READY, ui.status)
        assertNotNull(ui.weather.getValue(SectionId.WIND).chart)
        assertTrue(ui.weather.getValue(SectionId.SUNSHINE).loading)
        testScheduler.advanceTimeBy(1_000)
        ui = history.ui.value
        assertNotNull(ui.weather.getValue(SectionId.SUNSHINE).chart)
        assertTrue(ui.weather.getValue(SectionId.AIR).loading)
        assertNull(ui.weather[SectionId.SEA])
        advanceUntilIdle()
        assertTrue(history.ui.value.weather.values.none { it.loading })
        assertNotNull(history.ui.value.weather[SectionId.SEA])
    }

    @Test
    fun `a refresh keeps a part whose read fails, says so, and a later one clears it`() = test {
        val history = history()
        val works = backend.account.onWeather
        val before = history.ui.value.weather.getValue(SectionId.AIR)
        backend.account.onWeather = { flowOf(Weather(), Samples.weather(it.from, it.to).copy(air = Part.Failed)) }
        history.refresh()
        advanceUntilIdle()
        assertEquals(before, history.ui.value.weather.getValue(SectionId.AIR))
        assertTrue(history.ui.value.refreshFailed)
        assertFalse(history.ui.value.refreshing)
        backend.account.onWeather = works
        history.refresh()
        advanceUntilIdle()
        assertFalse(history.ui.value.refreshFailed)
    }

    @Test
    fun `a part that failed at first is read again by Refresh`() = test {
        val works = backend.account.onWeather
        backend.account.onWeather = { flowOf(Samples.weather(it.from, it.to).copy(sunshine = Part.Failed)) }
        val history = history()
        assertTrue(history.ui.value.weather.getValue(SectionId.SUNSHINE).failed)
        assertFalse("its own row says it", history.ui.value.refreshFailed)
        backend.account.onWeather = works
        history.refresh()
        advanceUntilIdle()
        assertNotNull(history.ui.value.weather.getValue(SectionId.SUNSHINE).chart)
    }

    @Test
    fun `a late part of an earlier period is ignored`() = test {
        val history = history()
        backend.account.onWeather = { request ->
            flow {
                if (request.from == today.minusDays(89)) withContext(NonCancellable) { delay(5_000) }
                emit(Samples.weather(request.from, request.to))
            }
        }
        history.setPeriod(Period.QUARTER)
        testScheduler.advanceTimeBy(100)
        history.setPeriod(Period.WEEK)
        advanceUntilIdle()
        assertEquals(7, history.ui.value.weather.getValue(SectionId.SUNSHINE).chart!!.dates.size)
        assertEquals(7, history.ui.value.content!!.table.size)
    }

    @Test
    fun `each chart keeps its own date, and a few recorded days start picked`() = test {
        backend.account.onWeather = {
            flowOf(Samples.weather(it.from, it.to).copy(sunshine = Part.Ready(listOf(DailySunshine(today.minusDays(1), 60.0), DailySunshine(today.minusDays(3), 0.0)))))
        }
        val history = history()
        fun picked(id: SectionId) = history.ui.value.let { it.chartDate(id, it.weather.getValue(id).chart!!) }
        assertEquals(today.minusDays(1), picked(SectionId.SUNSHINE))
        assertNull(picked(SectionId.AIR))
        history.selectChartDate(SectionId.AIR, today)
        history.selectChartDate(SectionId.SUNSHINE, null)
        assertEquals(today, picked(SectionId.AIR))
        assertNull(picked(SectionId.SUNSHINE))
        assertNull(picked(SectionId.WIND))
    }

    @Test
    fun `open sections are remembered for other cities, periods and a new start`() = test {
        val app = app()
        val oslo = history(app)
        assertEquals(setOf(SectionId.TEMPERATURE), oslo.ui.value.openSections)
        oslo.setSectionOpen(SectionId.AIR, true)
        oslo.setSectionOpen(SectionId.TEMPERATURE, false)
        advanceUntilIdle()
        oslo.setPeriod(Period.WEEK)
        assertEquals(setOf(SectionId.AIR), oslo.ui.value.openSections)
        val lisbon = HistoryViewModel(app, Samples.lisbon.id, SavedStateHandle())
        assertEquals(setOf(SectionId.AIR), lisbon.ui.value.openSections)
        assertEquals(setOf(SectionId.AIR), history(app()).ui.value.openSections)
    }

    @Test
    fun `after midnight, a kept part loses the day that left the period`() = test {
        val first = today.minusDays(29)
        val history = HistoryViewModel(app(), Samples.oslo.id, SavedStateHandle())
        backend.account.onWeather = { request ->
            val all = Samples.weather(request.from, request.to)
            // The first day has the period's highest values.
            flowOf(
                all.copy(
                    air = Part.Ready(AirPeriod(listOf(AirReading(Slot.DAY, first, 300.0, 9.0, 12.0, null, null, null), AirReading(Slot.DAY, today, 30.0, 3.0, 1.0, null, null, null)))),
                    sea = Part.Ready(listOf(SeaReading(Slot.DAY, first, 25.0), SeaReading(Slot.DAY, today, 8.0))),
                ),
            )
        }
        advanceUntilIdle()
        assertEquals("300 Extremely poor", history.ui.value.weather.getValue(SectionId.AIR).key)
        assertEquals(first, history.ui.value.content!!.table.last().date)

        now = now.plusSeconds(24 * 3600)
        backend.account.onWeather = { flowOf(Weather(Part.Failed, Part.Failed, Part.Failed, Part.Failed)) }
        history.refresh()
        advanceUntilIdle()
        val ui = history.ui.value
        assertTrue(ui.refreshFailed)
        assertEquals(first.plusDays(1), ui.content!!.table.last().date)
        assertEquals("30 Fair", ui.weather.getValue(SectionId.AIR).key)
        assertEquals("8°C", ui.weather.getValue(SectionId.SEA).key)
    }

    @Test
    fun `the newest date opens when only later air rows bring one`() = test {
        backend.account.onHistory = { Loaded.Success(emptyList()) }
        backend.account.onWeather = { flow { delay(1_000); emit(Samples.weather(it.from, it.to)) } }
        val history = HistoryViewModel(app(), Samples.oslo.id, SavedStateHandle())
        testScheduler.advanceTimeBy(500)
        assertTrue(history.ui.value.content!!.table.isEmpty())
        assertEquals(emptySet<LocalDate>(), history.ui.value.openDates)
        advanceUntilIdle()
        assertEquals(setOf(today), history.ui.value.openDates)
    }

    @Test
    fun `later parts leave the rows alone once the user opened or closed one`() = test {
        val works = backend.account.onHistory
        val history = history()
        history.toggleDate(today)
        assertEquals(emptySet<LocalDate>(), history.ui.value.openDates)
        // The table empties, then fills again from air rows.
        backend.account.onHistory = { Loaded.Success(emptyList()) }
        backend.account.onWeather = { flow { emit(Weather(air = Part.Ready(AirPeriod(emptyList())))); delay(1_000); emit(Samples.weather(it.from, it.to)) } }
        history.refresh()
        advanceUntilIdle()
        assertEquals(emptySet<LocalDate>(), history.ui.value.openDates)
        // A new period starts afresh.
        backend.account.onHistory = works
        history.setPeriod(Period.WEEK)
        advanceUntilIdle()
        assertEquals(setOf(today), history.ui.value.openDates)
    }
}
