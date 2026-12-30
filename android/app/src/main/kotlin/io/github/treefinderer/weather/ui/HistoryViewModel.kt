package io.github.treefinderer.weather.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.treefinderer.weather.calc.DateRange
import io.github.treefinderer.weather.calc.HistoryContent
import io.github.treefinderer.weather.calc.endingOn
import io.github.treefinderer.weather.calc.historyContent
import io.github.treefinderer.weather.calc.todayIn
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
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
    val chartDate: LocalDate? = null,
)

/** One city's History. */
class HistoryViewModel(
    private val app: AppViewModel,
    private val cityId: Long,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private class Rows(val readings: List<Reading>, val range: DateRange)

    private val _ui = MutableStateFlow(
        HistoryUi(
            city = app.city(cityId),
            period = saved.get<String>(PERIOD)?.let(Period::valueOf) ?: Period.MONTH,
            source = saved.get<String>(SOURCE)?.let(SourceChoice::valueOf) ?: SourceChoice.AVERAGE,
            page = saved[PAGE] ?: 0,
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
        _ui.update { HistoryUi(city = it.city, period = period, source = it.source) }
        load(refresh = false)
    }

    /** Redraws from the loaded rows, without a request. */
    fun setSource(source: SourceChoice) {
        if (source == _ui.value.source) return
        saved[SOURCE] = source.name
        saved[PAGE] = 0
        _ui.update { it.copy(source = source, page = 0, chartDate = null) }
        redraw()
        openNewest()
    }

    fun setPage(page: Int) {
        if (page !in 0 until (_ui.value.content?.pages ?: 0)) return
        saved[PAGE] = page
        _ui.update { it.copy(page = page) }
        openNewest()
    }

    fun toggleDate(date: LocalDate) = _ui.update {
        it.copy(openDates = if (date in it.openDates) it.openDates - date else it.openDates + date)
    }

    fun selectChartDate(date: LocalDate?) = _ui.update { it.copy(chartDate = date) }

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
            val reply = app.repository.history(cityId, range.from, range.to)
            // Cancelling doesn't stop a reply that has already arrived.
            ensureActive()
            loadedAt = app.now()
            when (reply) {
                is Loaded.Success -> {
                    val first = rows == null
                    rows = Rows(reply.value, range)
                    val listFailed = list != null && list.await() !is Loaded.Success
                    ensureActive()
                    _ui.update { it.copy(status = HistoryStatus.READY, refreshing = false, refreshFailed = keep && listFailed) }
                    redraw()
                    if (first) openNewest()
                }
                is Loaded.SessionEnded -> app.sessionEnded()
                is Loaded.Gone -> end(HistoryStatus.GONE)
                is Loaded.Failed -> fail()
            }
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
            val content = historyContent(rows.readings, ui.source, unit, rows.range)
            ui.copy(
                content = content,
                page = ui.page.coerceAtMost(content.pages - 1),
                chartDate = ui.chartDate?.takeIf { it in content.chart.dates },
            )
        }
    }

    /** The newest date on the page starts open. */
    private fun openNewest() = _ui.update { ui ->
        ui.copy(openDates = setOfNotNull(ui.content?.page(ui.page)?.firstOrNull()?.date))
    }

    private companion object {
        const val PERIOD = "period"
        const val SOURCE = "source"
        const val PAGE = "page"
    }
}
