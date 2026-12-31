package io.github.treefinderer.weather.ui

import androidx.lifecycle.SavedStateHandle
import io.github.treefinderer.weather.FakeBackend
import io.github.treefinderer.weather.FakeMemory
import io.github.treefinderer.weather.FakePostcardFiles
import io.github.treefinderer.weather.FakeSections
import io.github.treefinderer.weather.Samples
import io.github.treefinderer.weather.calc.Activity
import io.github.treefinderer.weather.calc.DateRange
import io.github.treefinderer.weather.calc.Format
import io.github.treefinderer.weather.calc.Moment
import io.github.treefinderer.weather.calc.SectionGroup
import io.github.treefinderer.weather.calc.SectionId
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.model.AirPeriod
import io.github.treefinderer.weather.model.AirReading
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.DailySunshine
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.Pictures
import io.github.treefinderer.weather.model.Place
import io.github.treefinderer.weather.model.SeaReading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.model.Weather
import java.time.Instant
import java.time.LocalDate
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
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private var now = Instant.parse("2026-12-29T10:30:00Z")
    private val today = LocalDate.of(2026, 12, 29)
    private val backend = FakeBackend().apply { hasSession = true }
    private val sections = FakeSections()
    private val memory = FakeMemory()
    private val requests get() = backend.account.historyRequests

    @Before
    fun setMain() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMain() = Dispatchers.resetMain()

    private fun test(body: suspend TestScope.() -> Unit) = runTest(dispatcher, testBody = body)

    private fun TestScope.app() = AppViewModel(backend, SavedStateHandle(), sections, memory, FakePostcardFiles()) { now }.also { advanceUntilIdle() }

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
        val app = AppViewModel(backend, SavedStateHandle(), sections, memory, FakePostcardFiles()) { now }
        testScheduler.advanceTimeBy(100)
        val history = history(app, saved)
        val ui = history.ui.value
        assertEquals(HistoryStatus.READY, ui.status)
        assertEquals(listOf(Period.QUARTER, SourceChoice.OPEN_METEO, 2), listOf(ui.period, ui.source, ui.page))
        assertEquals(1, backend.account.citiesRequests)
    }

    @Test
    fun `coming back reloads only after more than 50 minutes`() = test {
        val history = history()
        now = now.plusSeconds(3000)
        history.shown()
        advanceUntilIdle()
        assertEquals(1, requests.size)
        now = now.plusSeconds(1)
        history.shown()
        advanceUntilIdle()
        assertEquals(2, requests.size)
    }

    // --- The picture viewer, linked to the chart and the table (spec 0029, phase 5) ---

    private val HistoryUi.step get() = viewer?.step

    /** The samples' newest finished day, which has pictures. */
    private val pictured = generateSequence(today.minusDays(1)) { it.minusDays(1) }.first { it.dayOfMonth % 7 != 0 && it.dayOfMonth !in 10..12 }

    @Test
    fun `the viewer opens on the newest picture, and follows late ones only until the user chose a step`() = test {
        val all = Samples.weather(today.minusDays(29), today)
        backend.account.onWeather = { flow { delay(1_000); emit(all) } }
        val history = HistoryViewModel(app(), Samples.oslo.id, SavedStateHandle())
        testScheduler.advanceTimeBy(500)
        assertEquals("no picture is known yet", Moment(today, Slot.DAY), history.ui.value.step)
        assertNull(history.ui.value.viewer!!.message)
        assertEquals(listOf(SectionId.TEMPERATURE, SectionId.PICTURES), history.ui.value.sections.map { it.id }.filter { it.group == SectionGroup.TEMPERATURE }.take(2))
        advanceUntilIdle()
        assertEquals(Moment(pictured, Slot.DAY), history.ui.value.step)
        assertEquals(listOf("Day (12pm), ${Format.day(pictured)}"), history.ui.value.sections.single { it.id == SectionId.PICTURES }.captions)

        val other = HistoryViewModel(app(), Samples.oslo.id, SavedStateHandle())
        testScheduler.advanceTimeBy(500)
        other.selectStep(Moment(today, Slot.NIGHT), StepFrom.CHART)
        advanceUntilIdle()
        assertEquals("the user's own", Moment(today, Slot.NIGHT), other.ui.value.step)
        assertEquals("The satellite picture for Night (12am), Dec 29 is saved after midnight, city time.", other.ui.value.viewer!!.message)
    }

    @Test
    fun `a step stays with another source, and starts again with another period`() = test {
        val history = history()
        val step = Moment(today.minusDays(4), Slot.NIGHT)
        history.selectStep(step, StepFrom.VIEWER)
        assertEquals(StepFrom.VIEWER, history.ui.value.stepFrom)
        history.setSource(SourceChoice.MET_NORWAY)
        assertEquals(step, history.ui.value.step)
        history.selectStep(Moment(today.plusDays(1), Slot.DAY), StepFrom.CHART)
        assertEquals("not one of the steps", step, history.ui.value.step)
        history.setPeriod(Period.WEEK)
        assertNull("no old picture under a new period", history.ui.value.viewer)
        advanceUntilIdle()
        assertEquals(Moment(pictured, Slot.DAY), history.ui.value.step)
    }

    @Test
    fun `opening a row selects its date and keeps the slot when it can`() = test {
        val history = history()
        history.selectStep(Moment(today, Slot.NIGHT), StepFrom.CHART)
        val row = today.minusDays(3)
        history.toggleDate(row)
        assertEquals(Moment(row, Slot.NIGHT) to StepFrom.ELSEWHERE, history.ui.value.run { step to stepFrom })
        history.toggleDate(today)
        assertEquals("closing one selects nothing", row, history.ui.value.step?.date)

        // A date with only one of the two.
        val only = today.minusDays(5)
        backend.account.onHistory = { Loaded.Success(Samples.readings(it.from, it.to).filter { r -> r.date != only || r.slot == Slot.DAY }) }
        backend.account.onWeather = { flowOf(Samples.weather(it.from, it.to).copy(pictures = Part.Ready(Pictures(emptyList())))) }
        history.setPeriod(Period.WEEK)
        advanceUntilIdle()
        history.selectStep(Moment(today, Slot.NIGHT), StepFrom.CHART)
        history.toggleDate(only)
        assertEquals(Moment(only, Slot.DAY), history.ui.value.step)
    }

    @Test
    fun `a row shows its picture, and the way back is to that row`() = test {
        val history = history()
        history.selectStep(Moment(today, Slot.NIGHT), StepFrom.CHART)
        val night = Samples.picture(Samples.oslo, pictured, Slot.DAY)
        backend.account.onWeather = { flowOf(Samples.weather(it.from, it.to).copy(pictures = Part.Ready(Pictures(listOf(night))))) }
        history.refresh()
        advanceUntilIdle()
        assertEquals("a refresh keeps the step", Moment(today, Slot.NIGHT), history.ui.value.step)
        history.showPicture(pictured, 40f)
        advanceUntilIdle()
        val ui = history.ui.value
        assertEquals("the slot that has the picture", Moment(pictured, Slot.DAY), ui.step)
        assertTrue(SectionId.PICTURES in ui.openSections)
        assertEquals(WayBack(null, pictured, 40f) to "Daily readings", ui.wayBack to ui.wayBack?.title)
        history.refresh()
        advanceUntilIdle()
        assertNotNull("the row is still there", history.ui.value.wayBack)
        history.setSource(SourceChoice.OPEN_METEO)
        assertNull(history.ui.value.wayBack)
    }

    @Test
    fun `a refresh that can't read or sign the pictures keeps the earlier ones`() = test {
        val history = history()
        val before = history.ui.value.viewer?.picture
        assertNotNull(before)
        val works = backend.account.onWeather
        val unsigned = Pictures(listOf(Samples.picture(Samples.oslo, pictured, Slot.DAY).copy(address = null)), failed = true)
        for (part in listOf(Part.Failed, Part.Ready(unsigned))) {
            backend.account.onWeather = { flowOf(Weather(), Samples.weather(it.from, it.to).copy(pictures = part)) }
            history.refresh()
            advanceUntilIdle()
            assertEquals(before, history.ui.value.viewer?.picture)
            assertTrue(history.ui.value.refreshFailed)
        }
        backend.account.onWeather = works
        history.refresh()
        advanceUntilIdle()
        assertFalse(history.ui.value.refreshFailed)

        // With nothing to keep, it says so.
        backend.account.onWeather = { flowOf(Samples.weather(it.from, it.to).copy(pictures = Part.Ready(unsigned))) }
        history.setPeriod(Period.WEEK)
        advanceUntilIdle()
        assertEquals("Picture unavailable" to null, history.ui.value.viewer?.run { message to picture })
    }

    @Test
    fun `choosing a step gets new addresses once the old ones have nearly ended`() = test {
        val history = history()
        history.selectStep(Moment(today, Slot.DAY), StepFrom.CHART)
        advanceUntilIdle()
        assertEquals(1, requests.size)
        now = now.plusSeconds(3001)
        history.selectStep(Moment(pictured, Slot.DAY), StepFrom.CHART)
        assertTrue(history.ui.value.refreshing)
        history.selectStep(Moment(pictured, Slot.NIGHT), StepFrom.CHART)
        advanceUntilIdle()
        assertEquals("one load for both", 2, requests.size)
        assertEquals(Moment(pictured, Slot.NIGHT), history.ui.value.step)
    }

    @Test
    fun `addresses that ended are asked for again at the next return after a failure, once each time`() = test {
        val works = backend.account.onHistory
        val worksWeather = backend.account.onWeather
        val history = history()
        fun back() = history.shown().also { advanceUntilIdle() }

        // While the addresses still work, a failure is as before: nothing is tried again.
        backend.account.onHistory = { Loaded.Failed }
        now = now.plusSeconds(600)
        history.refresh()
        advanceUntilIdle()
        back()
        assertEquals(2, requests.size)

        // They ended, and the load for new ones fails.
        now = now.plusSeconds(3001)
        back()
        assertEquals(3, requests.size)
        assertTrue(history.ui.value.refreshFailed)
        history.selectStep(Moment(pictured, Slot.NIGHT), StepFrom.CHART)
        advanceUntilIdle()
        assertEquals("not at every step", 3, requests.size)
        back()
        assertEquals(4, requests.size)

        // Only the pictures fail.
        backend.account.onHistory = works
        backend.account.onWeather = { flowOf(Samples.weather(it.from, it.to).copy(pictures = Part.Failed)) }
        back()
        assertEquals(5, requests.size)
        backend.account.onWeather = worksWeather
        back()
        assertEquals(6, requests.size)
        assertFalse(history.ui.value.refreshFailed)
        back()
        assertEquals("they are new", 6, requests.size)
    }

    @Test
    fun `pictures are asked for only for the city on show`() = test {
        val history = history()
        history.setComparison(Samples.lisbon.id)
        advanceUntilIdle()
        assertEquals(mapOf(Samples.oslo.id to true, Samples.lisbon.id to false), requests.associate { it.cityId to it.pictures })
    }

    @Test
    fun `a late reply with an earlier period's pictures is ignored, and signing out leaves none`() = test {
        val app = app()
        val history = history(app)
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
        assertTrue(history.ui.value.content!!.steps.all { it.date >= today.minusDays(6) })
        app.signOut()
        advanceUntilIdle()
        assertNull(history.ui.value.viewer)
    }

    // --- Postcard (spec 0031) ---

    @Test
    fun `a postcard is the viewer's step, waits for the pictures, and stays as it was made`() = test {
        backend.account.onWeather = { request ->
            flow {
                emit(Samples.weather(request.from, request.to).copy(pictures = Part.Loading))
                delay(1_000)
                emit(Samples.weather(request.from, request.to))
            }
        }
        val app = app()
        val history = HistoryViewModel(app, Samples.oslo.id, SavedStateHandle())
        testScheduler.advanceTimeBy(500)
        assertFalse(history.ui.value.postcardReady)
        assertNull(history.postcard())
        advanceUntilIdle()
        assertTrue(history.ui.value.postcardReady)
        val made = history.postcard()!!
        val before = made.words("", drawn = true).all
        val step = history.ui.value.viewer!!.step
        assertEquals("postcard-oslo-${step.date}.png", made.fileName)
        history.selectStep(history.ui.value.viewer!!.older!!, StepFrom.VIEWER)
        history.setSource(SourceChoice.MET_NORWAY)
        app.setUnit(TemperatureUnit.F)
        advanceUntilIdle()
        assertEquals(before, made.words("", drawn = true).all)
        assertFalse(before == history.postcard()!!.words("", drawn = true).all)

        backend.account.onWeather = { flowOf(Samples.weather(it.from, it.to).copy(pictures = Part.Failed)) }
        history.refresh()
        advanceUntilIdle()
        assertTrue("without a picture there is still a postcard", history.ui.value.postcardReady)
        app.signOut()
        advanceUntilIdle()
        assertFalse(history.ui.value.postcardReady)
        assertNull(history.postcard())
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

    // --- Ranges and comparing (spec 0029, phase 2) ---

    private val lisbon = Samples.lisbon.id

    /** Lisbon is 3°C warmer than Oslo, which is what the Difference tile says. */
    private fun warmLisbon() {
        backend.account.onHistory = { request ->
            val rows = Samples.readings(request.from, request.to)
            Loaded.Success(if (request.cityId == lisbon) rows.map { it.copy(temperatureC = it.temperatureC!! + 3) } else rows)
        }
    }

    private val HistoryUi.difference get() = content?.difference?.value

    @Test
    fun `a custom range starts from the period on show and changes nothing until Apply`() = test {
        val history = history()
        history.setPeriod(Period.WEEK)
        advanceUntilIdle()
        history.openCustomRange()
        assertEquals(RangeForm(today.minusDays(6), today), history.ui.value.form)
        assertEquals("Custom range", history.ui.value.periodLabel)
        history.setFrom(LocalDate.of(2026, 11, 1))
        history.setTo(LocalDate.of(2026, 12, 5))
        assertEquals(7, history.ui.value.content!!.table.size)
        val before = requests.size
        history.applyRange()
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 11, 1) to LocalDate.of(2026, 12, 5), requests.last().let { it.from to it.to })
        assertEquals(35, history.ui.value.content!!.table.size)
        assertEquals("Weekly averages", history.ui.value.content!!.averages!!.title)
        // The same range again needs no request.
        history.applyRange()
        advanceUntilIdle()
        assertEquals(before + 1, requests.size)
        // The preset that was there before works again, and the fields go.
        history.setPeriod(Period.WEEK)
        advanceUntilIdle()
        assertEquals(7, history.ui.value.content!!.table.size)
        assertNull(history.ui.value.form)
    }

    @Test
    fun `each problem with a range is said, and the content stays`() = test {
        val history = history()
        history.openCustomRange()
        fun problem(from: LocalDate, to: LocalDate): String? {
            history.setFrom(from)
            history.setTo(to)
            history.applyRange()
            return history.ui.value.form!!.problem
        }
        assertEquals("The start date must be on or before the end date.", problem(today, today.minusDays(1)))
        assertEquals("The end date can't be after today in this city (Dec 29).", problem(today, today.plusDays(1)))
        assertEquals("Choose a range of at most 366 days.", problem(today.minusDays(366), today))
        assertEquals(1, requests.size)
        assertEquals(30, history.ui.value.content!!.table.size)
        // Closing the fields without Apply asks for nothing.
        history.setPeriod(Period.MONTH)
        assertNull(history.ui.value.form)
        assertEquals(1, requests.size)
        history.openCustomRange()
        assertNull(problem(today.minusDays(365), today))
    }

    @Test
    fun `a second city loads for the same dates and leaves the first alone`() = test {
        warmLisbon()
        val history = history()
        history.setPage(0)
        history.selectChartDate(SectionId.WIND, today)
        assertEquals(listOf(Samples.lisbon), history.ui.value.choices)
        history.setComparison(lisbon)
        var ui = history.ui.value
        assertEquals("Loading Lisbon…", ui.comparisonMessage)
        assertEquals(HistoryStatus.READY, ui.status)
        assertEquals("–", ui.difference)
        advanceUntilIdle()
        ui = history.ui.value
        assertEquals("Lisbon 3.0°C warmer", ui.difference)
        assertNull(ui.comparisonMessage)
        assertEquals(listOf(Samples.oslo.id, lisbon), requests.map { it.cityId })
        assertEquals(requests[0].from to requests[0].to, requests[1].from to requests[1].to)
        assertEquals(today, ui.chartDates[SectionId.WIND])
        assertTrue(ui.weather.getValue(SectionId.SUNSHINE).compared!!.startsWith("Lisbon "))
        history.setComparison(null)
        assertNull(history.ui.value.content!!.difference)
        assertNull(history.ui.value.comparison)
    }

    @Test
    fun `a new period loads both cities, and late replies for the earlier comparison are ignored`() = test {
        warmLisbon()
        val works = backend.account.onHistory
        val history = history()
        backend.account.onHistory = { request ->
            if (request.cityId == lisbon && request.from == today.minusDays(29)) withContext(NonCancellable) { delay(5_000) }
            works(request)
        }
        history.setComparison(lisbon)
        testScheduler.advanceTimeBy(100)
        history.setPeriod(Period.WEEK)
        testScheduler.advanceTimeBy(100)
        val expected = "On average over 14 shared readings"
        assertEquals(expected, history.ui.value.content!!.difference!!.caption)
        advanceUntilIdle()
        assertEquals(expected, history.ui.value.content!!.difference!!.caption)
        // The same for a comparison that has ended.
        backend.account.onHistory = { withContext(NonCancellable) { delay(5_000) }; works(it) }
        history.setComparison(null)
        history.setComparison(lisbon)
        testScheduler.advanceTimeBy(100)
        history.setComparison(null)
        advanceUntilIdle()
        assertNull(history.ui.value.content!!.difference)
        assertNull(history.ui.value.comparisonMessage)
    }

    @Test
    fun `a second city that fails says so, and Refresh or choosing it again retries`() = test {
        warmLisbon()
        val works = backend.account.onHistory
        backend.account.onHistory = { if (it.cityId == lisbon) Loaded.Failed else works(it) }
        val history = history()
        history.setComparison(lisbon)
        advanceUntilIdle()
        assertEquals("Couldn't load Lisbon's readings.", history.ui.value.comparisonMessage)
        assertTrue(history.ui.value.comparisonFailed)
        assertFalse(history.ui.value.refreshFailed)
        assertEquals(30, history.ui.value.content!!.table.size)
        history.setComparison(lisbon)
        advanceUntilIdle()
        assertEquals(3, requests.size)
        backend.account.onHistory = works
        history.refresh()
        advanceUntilIdle()
        assertEquals("Lisbon 3.0°C warmer", history.ui.value.difference)
        // A later refresh that fails keeps what it had.
        backend.account.onHistory = { if (it.cityId == lisbon) Loaded.Failed else works(it) }
        history.refresh()
        advanceUntilIdle()
        assertEquals("Lisbon 3.0°C warmer", history.ui.value.difference)
        assertTrue(history.ui.value.refreshFailed)
        assertFalse(history.ui.value.refreshing)
    }

    @Test
    fun `a second city without readings says so`() = test {
        backend.account.onHistory = { Loaded.Success(if (it.cityId == lisbon) emptyList() else Samples.readings(it.from, it.to)) }
        val history = history()
        history.setComparison(lisbon)
        advanceUntilIdle()
        assertEquals("No readings for Lisbon in this period.", history.ui.value.comparisonMessage)
        assertFalse(history.ui.value.comparisonFailed)
        assertEquals("No shared readings in this period", history.ui.value.content!!.difference!!.caption)
    }

    @Test
    fun `a second city that the demo doesn't have ends the comparison`() = test {
        backend.account.onHistory = { if (it.cityId == lisbon) Loaded.Gone else Loaded.Success(Samples.readings(it.from, it.to)) }
        val saved = SavedStateHandle()
        val history = history(saved = saved)
        history.setComparison(lisbon)
        advanceUntilIdle()
        val ui = history.ui.value
        assertEquals(HistoryStatus.READY, ui.status)
        assertEquals("Couldn't load Lisbon's readings.", ui.comparisonMessage)
        assertTrue(ui.comparisonFailed)
        assertNull(ui.comparisonId)
        assertNull(ui.content!!.difference)
        assertNull(saved.get<Long>("compare"))
        history.setPeriod(Period.WEEK)
        advanceUntilIdle()
        assertNull(history.ui.value.comparisonMessage)
    }

    @Test
    fun `a second city that leaves the list ends the comparison, and one city has nothing to compare with`() = test {
        val history = history()
        history.setComparison(lisbon)
        advanceUntilIdle()
        backend.account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, Samples.cities.take(1))) }
        history.refresh()
        advanceUntilIdle()
        val ui = history.ui.value
        assertEquals(HistoryStatus.READY, ui.status)
        assertNull(ui.content!!.difference)
        assertNull(ui.comparisonId)
        assertTrue(ui.choices.isEmpty())
        assertFalse(ui.refreshing)
    }

    @Test
    fun `after a restart the range and the second city are back`() = test {
        warmLisbon()
        val saved = SavedStateHandle()
        history(saved = saved).apply {
            openCustomRange()
            setFrom(today.minusDays(70))
            applyRange()
            setComparison(lisbon)
            setPage(1)
        }
        advanceUntilIdle()
        val kept = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        backend.account.onCities = { delay(1_000); Loaded.Success(CityList(TemperatureUnit.C, Samples.cities)) }
        requests.clear()
        val app = AppViewModel(backend, SavedStateHandle(), sections, memory, FakePostcardFiles()) { now }
        testScheduler.advanceTimeBy(100)
        val ui = history(app, kept).ui.value
        assertEquals(DateRange(today.minusDays(70), today), ui.custom)
        assertEquals(RangeForm(today.minusDays(70), today), ui.form)
        assertEquals("Lisbon 3.0°C warmer", ui.difference)
        assertEquals(setOf(Samples.oslo.id, lisbon), requests.map { it.cityId }.toSet())
        assertEquals(71, ui.content!!.table.size)
    }

    private val far = today.minusDays(40)

    private fun TestScope.withFarDay(): HistoryViewModel {
        backend.account.onHistory = { Loaded.Success(Samples.withGaps(Samples.readings(it.from, it.to), setOf(far, today))) }
        return history().also {
            it.setPeriod(Period.QUARTER)
            advanceUntilIdle()
        }
    }

    @Test
    fun `a day with a large gap opens and marks its row on its own page`() = test {
        val history = withFarDay()
        assertEquals(listOf(today, far), history.ui.value.content!!.agreement!!.days.map { it.date })
        history.showDay(SectionId.AGREEMENT, far, 120f)
        var ui = history.ui.value
        assertEquals(1, ui.page)
        assertEquals(far, ui.marked)
        assertTrue(far in ui.openDates)
        assertEquals(WayBack(SectionId.AGREEMENT, far, 120f), ui.wayBack)
        history.endWayBack()
        ui = history.ui.value
        assertEquals("the row stays marked", far, ui.marked)
        assertNull(ui.wayBack)
        history.refresh()
        advanceUntilIdle()
        assertEquals(far, history.ui.value.marked)
        // The next one takes its place.
        history.showDay(SectionId.AGREEMENT, today, 0f)
        assertEquals(0 to today, history.ui.value.let { it.page to it.marked })
    }

    @Test
    fun `the mark and the way back go with a new page, source, second city, period or unit`() = test {
        val history = withFarDay()
        fun gone(what: String, change: () -> Unit) {
            history.showDay(SectionId.AGREEMENT, far, 0f)
            assertNotNull(history.ui.value.wayBack)
            change()
            assertNull(what, history.ui.value.marked)
            assertNull(what, history.ui.value.wayBack)
        }
        gone("page") { history.setPage(0) }
        gone("source") { history.setSource(SourceChoice.MET_NORWAY) }
        gone("second city") { history.setComparison(lisbon) }
        advanceUntilIdle()
        backend.account.onCities = { Loaded.Success(CityList(TemperatureUnit.F, Samples.cities)) }
        gone("unit") {
            history.refresh()
            advanceUntilIdle()
        }
        gone("period") { history.setPeriod(Period.WEEK) }
    }

    private fun HistoryViewModel.assertNoMark() {
        assertNull(ui.value.marked)
        assertNull(ui.value.wayBack)
    }

    @Test
    fun `the mark and the way back go when the city leaves the list`() = test {
        val history = withFarDay()
        history.showDay(SectionId.AGREEMENT, far, 0f)
        backend.account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, Samples.cities.drop(1))) }
        history.refresh()
        advanceUntilIdle()
        assertEquals(HistoryStatus.GONE, history.ui.value.status)
        history.assertNoMark()
    }

    @Test
    fun `the mark and the way back go when the second city leaves the list`() = test {
        val history = withFarDay()
        history.setComparison(lisbon)
        advanceUntilIdle()
        history.showDay(SectionId.AGREEMENT, far, 0f)
        backend.account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, Samples.cities.filter { it.city.id != lisbon })) }
        history.refresh()
        advanceUntilIdle()
        assertEquals(HistoryStatus.READY, history.ui.value.status)
        assertNull(history.ui.value.comparisonId)
        history.assertNoMark()
    }

    @Test
    fun `the mark and the way back go when the demo no longer has the second city`() = test {
        val history = withFarDay()
        history.setComparison(lisbon)
        advanceUntilIdle()
        history.showDay(SectionId.AGREEMENT, far, 0f)
        val before = backend.account.onHistory
        backend.account.onHistory = { if (it.cityId == lisbon) Loaded.Gone else before(it) }
        history.refresh()
        advanceUntilIdle()
        assertEquals("Couldn't load Lisbon's readings.", history.ui.value.comparisonMessage)
        history.assertNoMark()
    }

    @Test
    fun `the averages and the source agreement keep their picked dates over a redraw`() = test {
        val history = withFarDay()
        val week = history.ui.value.content!!.averages!!.chart!!.dates.first()
        history.selectChartDate(SectionId.AVERAGES, week)
        history.selectChartDate(SectionId.AGREEMENT, far)
        history.setComparison(lisbon)
        advanceUntilIdle()
        assertEquals(week, history.ui.value.chartDates[SectionId.AVERAGES])
        assertEquals(far, history.ui.value.chartDates[SectionId.AGREEMENT])
    }

    // --- Explore (spec 0029, phase 3) ---

    private val explore get() = { history: HistoryViewModel -> history.ui.value.explore!! }

    /** Always deals the first card left, which is this city's newest day. */
    private fun TestScope.dealing(app: AppViewModel = app(), saved: SavedStateHandle = SavedStateHandle()) =
        HistoryViewModel(app, Samples.oslo.id, saved, random = { 0.0 }).also { advanceUntilIdle() }

    private fun HistoryViewModel.canPlay() = explore(this).game.run { showPlay && playEnabled }

    @Test
    fun `Explore follows the other sections, and is gone without readings`() = test {
        val history = history()
        assertEquals(listOf(SectionId.STORY, SectionId.GOOD_DAYS, SectionId.GAME), history.ui.value.sections.takeLast(3).map { it.id })
        backend.account.onHistory = { Loaded.Success(emptyList()) }
        backend.account.onWeather = { flowOf(Weather(Part.NotOffered, Part.NotOffered, Part.NotOffered, Part.NotOffered)) }
        history.setPeriod(Period.WEEK)
        advanceUntilIdle()
        assertNull(history.ui.value.explore)
        assertTrue(history.ui.value.sections.isEmpty())
    }

    @Test
    fun `the story's week stays with a new source and starts again with a new period`() = test {
        val history = history()
        history.showWeek(2)
        assertEquals(2, explore(history).story!!.week)
        history.setSource(SourceChoice.MET_NORWAY)
        assertEquals(2, explore(history).story!!.week)
        history.setPeriod(Period.QUARTER)
        advanceUntilIdle()
        assertEquals(0, explore(history).story!!.week)
        history.showWeek(99)
        val last = explore(history).story!!
        assertFalse(last.hasPrevious)
        history.showWeek(last.week - 1)
        assertEquals(last.week - 1, explore(history).story!!.week)
    }

    @Test
    fun `the activity is remembered and shared, and a picked day can be shown`() = test {
        val mild = listOf(20L, 5L, 2L).map(today::minusDays)
        backend.account.onHistory = { Loaded.Success(Samples.mild(Samples.readings(it.from, it.to), mild.toSet())) }
        val app = app()
        val history = history(app)
        val other = HistoryViewModel(app, Samples.lisbon.id, SavedStateHandle()).also { advanceUntilIdle() }
        history.setActivity(Activity.STARS)
        assertEquals(Activity.STARS, memory.activity)
        assertEquals(Activity.STARS, explore(history).goodDays.activity)
        other.shown()
        assertEquals(Activity.STARS, explore(other).goodDays.activity)
        assertEquals(Activity.STARS, explore(history()).goodDays.activity)
        history.setActivity(Activity.RUN)
        val days = explore(history).goodDays
        assertEquals(mild, days.good.map { it.date })
        val first = days.pick(mild.first())!!
        history.pickGoodDay(first)
        assertEquals(first.date, explore(history).picked!!.date)
        val drawn = explore(history)
        history.pickGoodDay(first)
        assertSame("nothing is worked out again", drawn, explore(history))
        history.showDay(SectionId.GOOD_DAYS, first.date, 0f)
        assertEquals(WayBack(SectionId.GOOD_DAYS, first.date, 0f), history.ui.value.wayBack)
    }

    @Test
    fun `a game uses the readings on the page and asks only for the others`() = test {
        val history = dealing()
        requests.clear()
        history.play()
        assertFalse(history.canPlay())
        advanceUntilIdle()
        assertEquals(listOf(lisbon), requests.map { it.cityId })
        assertEquals("Dec 29 · Day (12pm)", explore(history).game.reading!!.time)
        history.answer(Samples.oslo.id)
        assertEquals("Right, it was Oslo.", explore(history).game.result)
        assertEquals("Streak 1 · Best 1", explore(history).score)
        assertEquals(1, memory.score!!.best)
        repeat(10) {
            history.nextCard()
            history.answer(Samples.oslo.id)
        }
        assertEquals("Round over: 10 of 10 right.", explore(history).game.result)
        history.refresh()
        advanceUntilIdle()
        assertEquals("a refresh keeps the round", "Play again", explore(history).game.next)
    }

    @Test
    fun `a game waits for the comparison that is still loading`() = test {
        val history = dealing()
        backend.account.onHistory = { delay(1_000); Loaded.Success(Samples.readings(it.from, it.to)) }
        requests.clear()
        history.setComparison(lisbon)
        history.play()
        testScheduler.advanceTimeBy(500)
        assertFalse(history.canPlay())
        advanceUntilIdle()
        assertEquals("one request serves both", listOf(lisbon), requests.map { it.cityId })
        assertNotNull(explore(history).game.reading)
    }

    @Test
    fun `cities with the same name are told apart everywhere in Explore`() = test {
        val twin = Samples.lisbon.copy(name = "Oslo")
        backend.account.onCities = { Loaded.Success(CityList(TemperatureUnit.C, Samples.cities.map { if (it.city.id == lisbon) it.copy(city = twin) else it })) }
        val history = dealing()
        history.play()
        advanceUntilIdle()
        val names = explore(history).game.answers.map { it.city.name }
        assertEquals(2, names.toSet().size)
        assertTrue(names.toString(), names.all { it.startsWith("Oslo") && it != "Oslo" })
        assertTrue(explore(history).story!!.story.text, names.first() in explore(history).story!!.story.text)
        assertTrue((explore(history).goodDays.sentence ?: names.first()).contains(names.first()))
    }

    @Test
    fun `a new period while the game loads never leaves it loading`() = test {
        val history = dealing()
        backend.account.onHistory = { if (it.cityId == lisbon) delay(60_000); Loaded.Success(Samples.readings(it.from, it.to)) }
        history.play()
        testScheduler.advanceTimeBy(100)
        assertFalse(history.canPlay())
        history.setPeriod(Period.WEEK)
        testScheduler.advanceTimeBy(100)
        assertTrue(history.canPlay())
        advanceUntilIdle()
        assertTrue("the late reply doesn't deal", history.canPlay())
        backend.account.onHistory = { Loaded.Success(Samples.readings(it.from, it.to)) }
        history.play()
        advanceUntilIdle()
        assertNotNull(explore(history).game.reading)
    }

    @Test
    fun `a session that ends while the game loads signs out and leaves no game`() = test {
        val app = app()
        val history = dealing(app)
        backend.account.onHistory = { Loaded.SessionEnded }
        history.play()
        advanceUntilIdle()
        assertFalse(app.session.value is Session.Open)
        assertNull(history.ui.value.explore)
        history.play()
        assertNull(history.ui.value.explore)
    }

    /** The demo has the same city ids as its owner's account. */
    @Test
    fun `a round doesn't outlive signing out, or entering or leaving the demo`() = test {
        val app = app()
        fun playing(): HistoryViewModel = dealing(app).also {
            it.play()
            advanceUntilIdle()
            assertNotNull(explore(it).game.reading)
        }
        fun assertGone(old: HistoryViewModel) {
            advanceUntilIdle()
            old.shown()
            old.nextCard()
            assertNull(old.ui.value.explore)
        }
        val account = playing()
        app.signOut()
        assertGone(account)
        app.openDemo()
        advanceUntilIdle()
        val fresh = dealing(app)
        assertTrue("the demo starts before Play", fresh.canPlay())
        assertGone(account)
        val demo = playing()
        app.exitDemo()
        assertGone(demo)
    }

    @Test
    fun `an answer in another city opens on its day, with the same period and source`() = test {
        val app = app()
        val date = today.minusDays(40)
        val saved = SavedStateHandle(mapOf("period" to "QUARTER", "source" to "MET_NORWAY", "date" to date.toString()))
        val history = HistoryViewModel(app, lisbon, saved)
        advanceUntilIdle()
        val ui = history.ui.value
        assertEquals(listOf(Period.QUARTER, SourceChoice.MET_NORWAY, null), listOf(ui.period, ui.source, ui.comparisonId))
        assertEquals(date, ui.marked)
        assertTrue(date in ui.openDates && ui.goToMarked)
        assertNull("Back leaves", ui.wayBack)
        assertNull("only once", saved.get<String>("date"))
        history.wentToMarked()
        history.refresh()
        advanceUntilIdle()
        assertFalse(history.ui.value.goToMarked)
    }

    // --- Cities added and removed meanwhile (spec 0029, phase 4) ---

    @Test
    fun `an added and a removed city reach the comparison, the game and its choices`() = test {
        val app = app()
        val history = history(app)
        val bergen = Place(3161732, "Bergen", "Vestland", "Norway", 60.39, 5.32, "Europe/Oslo")
        fun choices() = history.ui.value.choices.map { it.name }
        history.play()
        advanceUntilIdle()
        app.add(bergen)
        advanceUntilIdle()
        assertEquals(listOf("Bergen", "Lisbon"), choices().sorted())
        assertTrue("a round with the earlier cities ends", history.canPlay())
        requests.clear()
        history.play()
        advanceUntilIdle()
        assertTrue(bergen.id in requests.map { it.cityId })

        history.setComparison(Samples.lisbon.id)
        advanceUntilIdle()
        assertNotNull(history.ui.value.comparison)
        app.remove(Samples.lisbon)
        advanceUntilIdle()
        assertEquals(listOf("Bergen"), choices())
        history.play()
        advanceUntilIdle()
        assertEquals(listOf("Bergen", "Oslo"), explore(history).game.answers.map { it.city.name }.sorted())
        assertNull(history.ui.value.comparisonId)
        app.remove(Samples.oslo)
        advanceUntilIdle()
        assertEquals(HistoryStatus.GONE, history.ui.value.status)
        assertEquals("nothing else was loaded again", 1, backend.account.citiesRequests)
    }
}
