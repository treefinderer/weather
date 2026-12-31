package io.github.treefinderer.weather.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.treefinderer.weather.calc.Chart
import io.github.treefinderer.weather.calc.DateRange
import io.github.treefinderer.weather.calc.HistoryContent
import io.github.treefinderer.weather.calc.HistoryInput
import io.github.treefinderer.weather.calc.SectionId
import io.github.treefinderer.weather.calc.endingOn
import io.github.treefinderer.weather.calc.historyContent
import io.github.treefinderer.weather.calc.todayIn
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.HistoryRows
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.model.Weather
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate

enum class HistoryStatus { LOADING, READY, FAILED, GONE }

data class HistoryUi(
    val city: City? = null,
    val period: Period = Period.MONTH,
    val source: SourceChoice = SourceChoice.AVERAGE,
    val status: HistoryStatus = HistoryStatus.LOADING,
    val refreshing: Boolean = false,
    val refreshFailed: Boolean = false,
    /** Set while [status] is READY. */
    val content: HistoryContent? = null,
    val page: Int = 0,
    val openDates: Set<LocalDate> = emptySet(),
    /** Each chart's picked date. A chart whose pick was cleared has a null. */
    val chartDates: Map<SectionId, LocalDate?> = emptyMap(),
    val openSections: Set<SectionId> = emptySet(),
) {
    /** A chart's picked date. With only a few days recorded, the newest is picked from the start. */
    fun chartDate(id: SectionId, chart: Chart): LocalDate? =
        if (id in chartDates) chartDates[id] else if (chart.isSparse) chart.recorded.last() else null
}

/** One city's History. */
class HistoryViewModel(
    private val app: AppViewModel,
    private val cityId: Long,
    private val saved: SavedStateHandle,
) : ViewModel() {
    /** The user opened or closed a row of this period. */
    private var rowsTouched = false

    private class Rows(val rows: HistoryRows, val range: DateRange)

    private val _ui = MutableStateFlow(
        HistoryUi(
            city = app.city(cityId),
            period = saved.get<String>(PERIOD)?.let(Period::valueOf) ?: Period.MONTH,
            source = saved.get<String>(SOURCE)?.let(SourceChoice::valueOf) ?: SourceChoice.AVERAGE,
            page = saved[PAGE] ?: 0,
            openSections = app.openSections.value,
        ),
    )
    val ui: StateFlow<HistoryUi> = _ui.asStateFlow()

    private val session = app.session.value
    private var rows: Rows? = null
    private var unit = app.cities.value.list?.unit ?: TemperatureUnit.C
    private var loadJob: Job? = null
    private var loadedAt: Instant = Instant.MIN

    init {
        // A newer list can change the unit or no longer have this city.
        viewModelScope.launch {
            app.cities.collect { cities ->
                val list = cities.list ?: return@collect
                val city = app.city(cityId)
                if (city == null) {
                    end(HistoryStatus.GONE)
                } else {
                    _ui.update { it.copy(city = city) }
                    if (unit != list.unit) {
                        unit = list.unit
                        redraw()
                    }
                }
            }
        }
        viewModelScope.launch { app.openSections.collect { open -> _ui.update { it.copy(openSections = open) } } }
        // Navigation can keep this object after its screen is gone, so it drops its own data when the session ends.
        viewModelScope.launch {
            app.session.first { it != session }
            end(HistoryStatus.LOADING)
        }
        load(refresh = false)
    }

    private fun end(status: HistoryStatus) {
        loadJob?.cancel()
        rows = null
        _ui.update { it.copy(status = status, refreshing = false, refreshFailed = false, content = null) }
    }

    fun setPeriod(period: Period) {
        if (period == _ui.value.period) return
        saved[PERIOD] = period.name
        saved[PAGE] = 0
        rows = null
        rowsTouched = false
        _ui.update { HistoryUi(city = it.city, period = period, source = it.source, openSections = it.openSections) }
        load(refresh = false)
    }

    /** Redraws from the loaded rows, without a request. */
    fun setSource(source: SourceChoice) {
        if (source == _ui.value.source) return
        saved[SOURCE] = source.name
        saved[PAGE] = 0
        _ui.update { it.copy(source = source, page = 0, chartDates = emptyMap()) }
        redraw()
        openNewest()
    }

    fun setPage(page: Int) {
        if (page !in 0 until (_ui.value.content?.pages ?: 0)) return
        saved[PAGE] = page
        _ui.update { it.copy(page = page) }
        openNewest()
    }

    fun toggleDate(date: LocalDate) {
        rowsTouched = true
        _ui.update { it.copy(openDates = if (date in it.openDates) it.openDates - date else it.openDates + date) }
    }

    fun selectChartDate(id: SectionId, date: LocalDate?) = _ui.update { it.copy(chartDates = it.chartDates + (id to date)) }

    fun setSectionOpen(id: SectionId, open: Boolean) = app.setSectionOpen(id, open)

    fun refresh() {
        if (!_ui.value.refreshing) load(refresh = true)
    }

    fun tryAgain() = load(refresh = _ui.value.content != null)

    /** The screen came back. */
    fun shown() {
        val status = _ui.value.status
        if ((status == HistoryStatus.READY || status == HistoryStatus.FAILED) && app.isStale(loadedAt)) load(refresh = true)
    }

    /**
     * Loads the period's rows, and on a refresh the city list with its unit too. A new load cancels the one before it,
     * so a late reply can't replace a newer choice.
     */
    private fun load(refresh: Boolean) {
        loadJob?.cancel()
        val keep = _ui.value.content != null
        _ui.update {
            it.copy(status = if (keep) HistoryStatus.READY else HistoryStatus.LOADING, refreshing = keep, refreshFailed = keep && it.refreshFailed)
        }
        loadJob = viewModelScope.launch {
            // After a restart the list isn't there yet, and it says which time zone the dates are in.
            val list = if (refresh || app.city(cityId) == null) app.loadCities() else null
            if (app.city(cityId) == null && list?.await() !is Loaded.Success) return@launch fail()
            val city = app.city(cityId) ?: return@launch end(HistoryStatus.GONE)
            val range = _ui.value.period.endingOn(todayIn(city.timezone, app.now()))
            val before = rows?.rows?.weather
            var loaded = false
            var partFailed = false
            app.repository.history(cityId, range.from, range.to).collect { reply ->
                // Cancelling doesn't stop a reply that has already arrived.
                ensureActive()
                loadedAt = app.now()
                when (reply) {
                    is Loaded.Success -> {
                        loaded = true
                        val wasEmpty = _ui.value.content?.table.isNullOrEmpty()
                        val weather = reply.value.weather
                        partFailed = before != null && weather.lost(before)
                        rows = Rows(reply.value.copy(weather = weather.keeping(before, range)), range)
                        // On a refresh the progress line runs until the last part is here.
                        _ui.update { it.copy(status = HistoryStatus.READY) }
                        redraw()
                        // The first rows can be air rows that arrive after an empty list of readings.
                        if (wasEmpty && !rowsTouched) openNewest()
                    }
                    is Loaded.SessionEnded -> app.sessionEnded()
                    is Loaded.Gone -> end(HistoryStatus.GONE)
                    is Loaded.Failed -> fail()
                }
            }
            if (!loaded) return@launch
            val listFailed = list != null && list.await() !is Loaded.Success
            ensureActive()
            _ui.update { it.copy(refreshing = false, refreshFailed = keep && (listFailed || partFailed)) }
        }
    }

    private fun fail() {
        loadedAt = app.now()
        _ui.update {
            if (it.content != null) it.copy(refreshing = false, refreshFailed = true) else it.copy(status = HistoryStatus.FAILED)
        }
    }

    /** Works the content out again, keeping the page and the chart's date when they still exist. */
    private fun redraw() {
        val rows = rows ?: return
        _ui.update { ui ->
            val today = todayIn(ui.city?.timezone, app.now())
            val content = historyContent(HistoryInput(rows.rows, ui.source, unit, rows.range, today, ui.city?.lat))
            val charts = content.sections.associate { it.id to it.chart }
            ui.copy(
                content = content,
                page = ui.page.coerceAtMost(content.pages - 1),
                chartDates = ui.chartDates.filter { (id, date) -> date == null || charts[id]?.dates?.contains(date) == true },
            )
        }
    }

    /** The newest date on the page starts open. */
    private fun openNewest() = _ui.update { ui ->
        ui.copy(openDates = setOfNotNull(ui.content?.page(ui.page)?.firstOrNull()?.date))
    }

    private fun <T> Part<T>.orEarlier(earlier: Part<T>, inRange: (T) -> T): Part<T> =
        if (earlier is Part.Ready && (this is Part.Loading || this is Part.Failed)) Part.Ready(inRange(earlier.value)) else this

    /**
     * A refresh keeps the parts it had until newer ones arrive, and when those fail. After midnight in the city the period
     * has moved on, so rows outside [range] are left out.
     */
    private fun Weather.keeping(before: Weather?, range: DateRange): Weather {
        if (before == null) return this
        val dates = range.from..range.to
        return Weather(
            air = air.orEarlier(before.air) { kept -> kept.copy(rows = kept.rows.filter { it.date in dates }) },
            sea = sea.orEarlier(before.sea) { kept -> kept.filter { it.date in dates } },
            precipitation = precipitation.orEarlier(before.precipitation) { kept -> kept.filter { it.date in dates } },
            sunshine = sunshine.orEarlier(before.sunshine) { kept -> kept.filter { it.date in dates } },
        )
    }

    /** Whether a part that [before] had couldn't be read again. */
    private fun Weather.lost(before: Weather): Boolean = listOf(
        air to before.air, sea to before.sea, precipitation to before.precipitation, sunshine to before.sunshine,
    ).any { (new, old) -> new is Part.Failed && old is Part.Ready }

    private companion object {
        const val PERIOD = "period"
        const val SOURCE = "source"
        const val PAGE = "page"
    }
}
