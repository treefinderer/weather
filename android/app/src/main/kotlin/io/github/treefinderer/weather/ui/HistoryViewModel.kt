package io.github.treefinderer.weather.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.treefinderer.weather.calc.Activity
import io.github.treefinderer.weather.calc.Chart
import io.github.treefinderer.weather.calc.CityGame
import io.github.treefinderer.weather.calc.Comparison
import io.github.treefinderer.weather.calc.DateRange
import io.github.treefinderer.weather.calc.Explore
import io.github.treefinderer.weather.calc.GameCity
import io.github.treefinderer.weather.calc.GameRequest
import io.github.treefinderer.weather.calc.GameView
import io.github.treefinderer.weather.calc.HistoryContent
import io.github.treefinderer.weather.calc.HistoryInput
import io.github.treefinderer.weather.calc.Moment
import io.github.treefinderer.weather.calc.PickedDay
import io.github.treefinderer.weather.calc.Postcard
import io.github.treefinderer.weather.calc.RangeCheck
import io.github.treefinderer.weather.calc.Section
import io.github.treefinderer.weather.calc.SectionId
import io.github.treefinderer.weather.calc.Viewer
import io.github.treefinderer.weather.calc.checkRange
import io.github.treefinderer.weather.calc.comparableCities
import io.github.treefinderer.weather.calc.comparison
import io.github.treefinderer.weather.calc.defaultStep
import io.github.treefinderer.weather.calc.endingOn
import io.github.treefinderer.weather.calc.explore
import io.github.treefinderer.weather.calc.historyContent
import io.github.treefinderer.weather.calc.postcard
import io.github.treefinderer.weather.calc.shortName
import io.github.treefinderer.weather.calc.todayIn
import io.github.treefinderer.weather.calc.viewer
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.data.gameReadings
import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.HistoryRows
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.Pictures
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.model.Weather
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class HistoryStatus { LOADING, READY, FAILED, GONE }

/** The custom range as its form has it, before Apply. [problem] says why the last Apply did nothing. */
data class RangeForm(val from: LocalDate? = null, val to: LocalDate? = null, val problem: String? = null)

/**
 * Where a control was that led away from it: in [section], opening [date]'s table row, or without one in that row itself,
 * showing its picture. [above] is how far it was under the bar, in pixels.
 */
data class WayBack(val section: SectionId?, val date: LocalDate, val above: Float) {
    val title: String get() = section?.title ?: "Daily readings"
}

/** Where the viewer's step was last chosen. Only that place says the new one aloud. */
enum class StepFrom { CHART, VIEWER, ELSEWHERE }

data class HistoryUi(
    val city: City? = null,
    val period: Period = Period.MONTH,
    /** The custom range on show. It takes the place of [period]. */
    val custom: DateRange? = null,
    /** Set while the custom range's fields show, also before the first Apply. */
    val form: RangeForm? = null,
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
    /** The cities to compare with. */
    val choices: List<City> = emptyList(),
    val comparisonId: Long? = null,
    val comparison: Comparison? = null,
    /** What is left to say about a comparison that ended by itself. */
    val comparisonEnded: String? = null,
    /** The date whose table row is marked. */
    val marked: LocalDate? = null,
    /** The picture viewer on its step, which the temperature chart and the table show too. Null when there is no step. */
    val viewer: Viewer? = null,
    val stepFrom: StepFrom = StepFrom.ELSEWHERE,
    /** The [viewer]'s step can go on a postcard: it is known which pictures there are, or that nobody knows. */
    val postcardReady: Boolean = false,
    /** Set while "Back to ..." shows. */
    val wayBack: WayBack? = null,
    /** All the days with a large gap show, not only the newest. */
    val allGapDays: Boolean = false,
    /** Set while [content] has a table. */
    val explore: Explore? = null,
    /** The marked row was asked for from another city's History, so the screen has to go to it. */
    val goToMarked: Boolean = false,
) {
    /** Every section on the page, in order. */
    val sections: List<Section>
        get() = content?.everySection.orEmpty().flatMap { if (it.id == SectionId.TEMPERATURE) listOfNotNull(it, pictures) else listOf(it) } + explore?.sections.orEmpty()

    private val pictures: Section? get() = viewer?.let { Section(SectionId.PICTURES, captions = listOf(it.step.label)) }

    val periodLabel: String get() = if (form != null) CUSTOM_RANGE else period.label
    val comparisonMessage: String? get() = comparisonEnded ?: comparison?.message
    val comparisonFailed: Boolean get() = comparisonEnded != null || comparison?.failed == true

    /** A chart's picked date. With only a few days recorded, the newest is picked from the start. */
    fun chartDate(id: SectionId, chart: Chart): LocalDate? =
        if (id in chartDates) chartDates[id] else if (chart.isSparse) chart.recorded.last() else null
}

const val CUSTOM_RANGE = "Custom range"

/** One city's History. */
class HistoryViewModel(
    private val app: AppViewModel,
    private val cityId: Long,
    private val saved: SavedStateHandle,
    random: () -> Double = Math::random,
) : ViewModel() {
    /** The user opened or closed a row of this period. */
    private var rowsTouched = false

    private class Rows(val rows: HistoryRows, val range: DateRange)

    private val _ui = MutableStateFlow(
        HistoryUi(
            city = app.city(cityId),
            period = saved.get<String>(PERIOD)?.let(Period::valueOf) ?: Period.MONTH,
            source = saved.get<String>(SOURCE)?.let(SourceChoice::valueOf) ?: SourceChoice.AVERAGE,
            custom = savedRange(),
            form = savedRange()?.let { RangeForm(it.from, it.to) },
            page = saved[PAGE] ?: 0,
            openSections = app.openSections.value,
            comparisonId = saved[COMPARE],
        ),
    )
    val ui: StateFlow<HistoryUi> = _ui.asStateFlow()

    private val session = app.session.value
    private var rows: Rows? = null
    private var unit = app.cities.value.list?.unit ?: TemperatureUnit.C
    private var listed: List<City>? = null
    private var loadJob: Job? = null
    private var loadedAt: Instant = Instant.MIN
    /** When the addresses of the pictures on show were given. */
    private var signedAt = Instant.MIN

    /** The dates of the latest load, for both cities. */
    private var range: DateRange? = null

    /** The second city of a comparison. It loads apart from the first, which it never holds up. */
    private var otherId: Long? = saved[COMPARE]
    private var other: Part<HistoryRows> = Part.Loading
    private var otherJob: Job? = null

    /** The latest refresh couldn't read all of the second city again. */
    private var otherLost = false

    /** The story's week, counted back from the newest, and the picked good day. */
    private var week = 0
    private var goodDay: LocalDate? = null

    /** It belongs to this History, and so to one session. */
    private val game = CityGame(app.memory, random)
    private var gameJob: Job? = null

    /** The viewer's step, and whether the user chose it. Until then it follows what is loaded. */
    private var step: Moment? = null
    private var stepChosen = false

    /** A date to show once its row is here. */
    private var target: LocalDate? = saved.get<String>(DATE)?.let(LocalDate::parse)

    init {
        // A newer list can change the unit or no longer have this city.
        viewModelScope.launch {
            app.cities.collect { cities ->
                val list = cities.list ?: return@collect
                val city = app.city(cityId)
                if (city == null) {
                    end(HistoryStatus.GONE)
                } else {
                    val all = list.cities.map { it.city }
                    val choices = comparableCities(cityId, all)
                    val changed = listed != null && listed != all
                    listed = all
                    _ui.update { it.copy(city = city, choices = choices) }
                    if (otherId != null && choices.none { it.id == otherId }) endComparison()
                    if (unit != list.unit) {
                        unit = list.unit
                        clearMark()
                        redraw()
                    } else if (changed) {
                        // A city was added or removed: the names and the game's cities can be others now.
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

    private fun savedRange(): DateRange? {
        val (from, to) = listOf(FROM, TO).map { LocalDate.parse(saved.get<String>(it) ?: return null) }
        return DateRange(from, to)
    }

    private fun end(status: HistoryStatus) {
        loadJob?.cancel()
        otherJob?.cancel()
        rows = null
        other = Part.Loading
        endGame()
        clearMark()
        _ui.update { it.copy(comparison = null, status = status, refreshing = false, refreshFailed = false, content = null, explore = null, viewer = null, postcardReady = false) }
    }

    fun setPeriod(period: Period) {
        // Also closes the custom range's fields when nothing was applied.
        _ui.update { it.copy(form = null) }
        if (period != _ui.value.period || _ui.value.custom != null) show(period, null)
    }

    /** Opens the custom range's fields, which start from the period on show. It stays until Apply. */
    fun openCustomRange() = _ui.update {
        val shown = range ?: it.custom ?: it.period.endingOn(today())
        it.copy(form = RangeForm(shown.from, shown.to))
    }

    fun setFrom(date: LocalDate) = _ui.update { it.copy(form = it.form?.copy(from = date)) }

    fun setTo(date: LocalDate) = _ui.update { it.copy(form = it.form?.copy(to = date)) }

    fun applyRange() {
        val form = _ui.value.form ?: return
        when (val check = checkRange(form.from, form.to, today())) {
            is RangeCheck.Problem -> _ui.update { it.copy(form = form.copy(problem = check.message)) }
            is RangeCheck.Valid -> {
                _ui.update { it.copy(form = form.copy(problem = null)) }
                if (check.range != _ui.value.custom) show(_ui.value.period, check.range)
            }
        }
    }

    /** The current date in the city. */
    fun today(): LocalDate = todayIn(_ui.value.city?.timezone, app.now())

    private fun show(period: Period, custom: DateRange?) {
        saved[PERIOD] = period.name
        saved[FROM] = custom?.from?.toString()
        saved[TO] = custom?.to?.toString()
        saved[PAGE] = 0
        rows = null
        forgetTarget()
        endGame()
        week = 0
        goodDay = null
        rowsTouched = false
        stepChosen = false
        range = null
        otherJob?.cancel()
        other = Part.Loading
        _ui.update {
            HistoryUi(
                city = it.city, period = period, custom = custom, form = it.form, source = it.source, openSections = it.openSections,
                choices = it.choices, comparisonId = otherId, comparison = compared(),
            )
        }
        load(refresh = false)
    }

    /** Compares with another city, or with none. The main city stays as it is. */
    fun setComparison(id: Long?) {
        // Choosing a city that failed tries it again.
        if (id == otherId && other !is Part.Failed) return
        changeOther(id, null)
    }

    private fun endComparison(message: String? = null) = changeOther(null, message)

    private fun changeOther(id: Long?, ended: String?) {
        otherId = id
        saved[COMPARE] = id
        other = Part.Loading
        clearMark()
        _ui.update { it.copy(comparisonId = id, comparisonEnded = ended) }
        loadOther()
        redraw()
    }

    private fun compared(): Comparison? {
        val cities = app.cities.value.list?.cities?.map { it.city }.orEmpty()
        val main = cities.find { it.id == cityId } ?: return null
        return comparison(main, cities.find { it.id == otherId } ?: return null, cities, app.now(), other)
    }

    /** Loads the second city for the dates of the first. Its earlier rows stay until newer ones arrive, and when that fails. */
    private fun loadOther() {
        otherJob?.cancel()
        otherLost = false
        val id = otherId ?: return
        val range = range ?: return
        val before = (other as? Part.Ready)?.value?.let { HistoryRows(it.readings.filter { row -> row.date in range.from..range.to }, it.weather.within(range)) }
        other = if (before != null) Part.Ready(before) else Part.Loading
        otherJob = viewModelScope.launch {
            app.repository.history(id, range.from, range.to).collect { reply ->
                ensureActive()
                when (reply) {
                    is Loaded.Success -> {
                        val weather = reply.value.weather
                        otherLost = before != null && weather.lost(before.weather)
                        other = Part.Ready(reply.value.copy(weather = weather.keeping(before?.weather)))
                    }
                    is Loaded.SessionEnded -> return@collect app.sessionEnded()
                    // The demo doesn't have the city.
                    is Loaded.Gone -> return@collect endComparison(compared()?.let { Comparison.couldNotLoad(it.name) })
                    is Loaded.Failed -> if (before == null) other = Part.Failed else otherLost = true
                }
                redraw()
            }
        }
    }

    /** Redraws from the loaded rows, without a request. */
    fun setSource(source: SourceChoice) {
        if (source == _ui.value.source) return
        saved[SOURCE] = source.name
        saved[PAGE] = 0
        clearMark()
        _ui.update { it.copy(source = source, page = 0, chartDates = emptyMap()) }
        redraw()
        openNewest()
    }

    fun setPage(page: Int) {
        if (page !in 0 until (_ui.value.content?.pages ?: 0)) return
        saved[PAGE] = page
        clearMark()
        _ui.update { it.copy(page = page) }
        openNewest()
    }

    /** Opens and marks [date]'s row, on its own page. The rest is for [wayBack][HistoryUi.wayBack]. */
    fun showDay(section: SectionId, date: LocalDate, above: Float) {
        val page = _ui.value.content?.pageOf(date) ?: return
        if (page != _ui.value.page) setPage(page)
        rowsTouched = true
        _ui.update { it.copy(openDates = it.openDates + date, marked = date, wayBack = WayBack(section, date, above)) }
    }

    /** "Back to ..." was used, or another jump took its place. The row stays marked. */
    fun endWayBack() = _ui.update { it.copy(wayBack = null) }

    /** Selects [step] in the viewer, the temperature chart and the table. */
    fun selectStep(step: Moment, from: StepFrom) {
        if (step !in _ui.value.content?.steps.orEmpty()) return
        this.step = step
        stepChosen = true
        _ui.update { it.copy(stepFrom = from).withViewer() }
        // The pictures' addresses have ended or soon will.
        if (_ui.value.status == HistoryStatus.READY && !_ui.value.refreshing && app.isStale(loadedAt)) load(refresh = true)
    }

    /** The viewer's step on [date], by day or by night as now when it can be. */
    private fun selectDate(date: LocalDate, among: (Moment) -> Boolean = { true }) {
        val steps = _ui.value.content?.steps.orEmpty().filter { it.date == date && among(it) }
        selectStep(steps.find { it.slot == step?.slot } ?: steps.firstOrNull() ?: return, StepFrom.ELSEWHERE)
    }

    /** Opens the viewer on [date]'s picture, from a button in its table row. */
    fun showPicture(date: LocalDate, above: Float) {
        val pictures = (rows?.rows?.weather?.pictures as? Part.Ready)?.value?.rows.orEmpty()
        selectDate(date) { step -> pictures.any { it.date == step.date && it.slot == step.slot } }
        setSectionOpen(SectionId.PICTURES, true)
        _ui.update { it.copy(wayBack = WayBack(null, date, above)) }
    }

    /** With the viewer on its step: the chosen one while there is one, or the website's default. */
    private fun HistoryUi.withViewer(): HistoryUi {
        val steps = content?.steps.orEmpty()
        val pictures = rows?.rows?.weather?.pictures ?: Part.Loading
        val now = step?.takeIf { stepChosen && it in steps } ?: defaultStep(steps, pictures).also { stepChosen = false }
        step = now
        return copy(viewer = now?.let { viewer(steps, it, pictures, today()) }, postcardReady = now != null && pictures !is Part.Loading)
    }

    /** The viewer's step as it is now, for a postcard that nothing changes later. */
    fun postcard(): Postcard? {
        val ui = _ui.value
        val rows = rows ?: return null
        val city = ui.city ?: return null
        val step = ui.viewer?.step?.takeIf { ui.postcardReady } ?: return null
        return postcard(rows.rows, ui.source, unit, step, city, shortName(city, listed.orEmpty()))
    }

    private fun clearMark() = _ui.update { it.copy(marked = null, wayBack = null) }

    /** The row that another city's History asked for, as soon as the page has it. */
    private fun showTarget() {
        val date = target ?: return
        forgetTarget()
        showDay(SectionId.GAME, date, 0f)
        endWayBack()
        if (_ui.value.marked != date) return
        viewModelScope.launch {
            // What is still arriving above the table would push the row away.
            withTimeoutOrNull(1_000) { while (rows?.rows?.weather?.isLoading == true) delay(50) }
            _ui.update { it.copy(goToMarked = it.marked == date) }
        }
    }

    private fun forgetTarget() {
        target = null
        saved[DATE] = null
    }

    /** The screen went to the marked row. */
    fun wentToMarked() = _ui.update { it.copy(goToMarked = false) }

    fun showWeek(week: Int) {
        this.week = week
        redrawExplore()
    }

    fun setActivity(activity: Activity) {
        app.memory.activity = activity
        redrawExplore()
    }

    fun pickGoodDay(day: PickedDay?) {
        goodDay = day?.date ?: return
        // A drag along the strip says the same day many times.
        if (goodDay != _ui.value.explore?.picked?.date) redrawExplore()
    }

    fun play() {
        if (rows == null) return
        val request = game.play() ?: return
        redrawExplore()
        gameJob?.cancel()
        gameJob = viewModelScope.launch {
            try {
                val readings = app.repository.gameReadings(request) { already(it, request) }
                if (readings == null) app.sessionEnded() else game.loaded(request, readings)
            } finally {
                // Nothing when the readings came. Otherwise the game would wait for ever.
                game.abandon(request)
                redrawExplore()
            }
        }
    }

    fun answer(cityId: Long) {
        game.answer(cityId)
        redrawExplore()
    }

    fun nextCard() {
        game.next()
        redrawExplore()
    }

    private fun endGame() {
        gameJob?.cancel()
        game.reset()
    }

    /** Readings the page has, or is getting for the comparison. Null when the game has to ask for them. */
    private suspend fun already(id: Long, request: GameRequest): Part<List<Reading>>? {
        if (id == cityId) return rows?.takeIf { it.range == request.range }?.let { Part.Ready(it.rows.readings) }
        if (id != otherId || range != request.range) return null
        val waited = other is Part.Loading
        if (waited) ui.first { it.comparisonId != id || it.comparison?.rows !is Part.Loading }
        if (id != otherId || range != request.range) return null
        return when (val now = other) {
            is Part.Ready -> Part.Ready(now.value.readings)
            // One that failed before Play is tried again.
            is Part.Failed -> now.takeIf { waited }
            is Part.Loading, is Part.NotOffered -> null
        }
    }

    /** Works out the story, the good days and the game again. */
    private fun redrawExplore() {
        val cities = app.cities.value.list?.cities?.map { it.city }.orEmpty()
        val main = cities.find { it.id == cityId }
        val rows = rows
        if (rows == null || main == null || _ui.value.content?.table.isNullOrEmpty()) return _ui.update { it.copy(explore = null) }
        val view = GameView(cityId, rows.range, _ui.value.source, cities.map { GameCity(it.id, shortName(it, cities)) })
        game.show(view)
        val explore = explore(input(rows), shortName(main, cities), week, app.memory.activity, goodDay, game.state, view)
        week = explore.story?.week ?: 0
        _ui.update { it.copy(explore = explore) }
    }

    private fun input(rows: Rows) = _ui.value.let { HistoryInput(rows.rows, it.source, unit, rows.range, today(), it.city?.lat, it.comparison) }

    fun showAllGapDays() = _ui.update { it.copy(allGapDays = true) }

    /** Opening a row also selects its date. */
    fun toggleDate(date: LocalDate) {
        rowsTouched = true
        if (date !in _ui.value.openDates) selectDate(date)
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
        // Another city's History can have changed the activity and the score.
        redrawExplore()
        if ((status == HistoryStatus.READY || status == HistoryStatus.FAILED) && app.isStale(loadedAt)) load(refresh = true)
        // The last load failed, and left pictures whose addresses have ended.
        else if (status == HistoryStatus.READY && !_ui.value.refreshing && hasAddresses() && app.isStale(signedAt)) load(refresh = true)
    }

    private fun hasAddresses() = (rows?.rows?.weather?.pictures as? Part.Ready)?.value?.rows.orEmpty().any { it.address != null }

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
            val range = _ui.value.custom ?: _ui.value.period.endingOn(todayIn(city.timezone, app.now()))
            this@HistoryViewModel.range = range
            loadOther()
            redraw()
            val before = rows?.rows?.weather
            var loaded = false
            var partFailed = false
            app.repository.history(cityId, range.from, range.to, pictures = true).collect { reply ->
                // Cancelling doesn't stop a reply that has already arrived.
                ensureActive()
                loadedAt = app.now()
                when (reply) {
                    is Loaded.Success -> {
                        loaded = true
                        val wasEmpty = _ui.value.content?.table.isNullOrEmpty()
                        val weather = reply.value.weather
                        partFailed = before != null && weather.lost(before)
                        if (weather.pictures is Part.Ready && !weather.pictures.failed) signedAt = app.now()
                        // Another day's period starts from its newest week.
                        if (rows?.range != range) week = 0
                        rows = Rows(reply.value.copy(weather = weather.keeping(before?.within(range))), range)
                        // On a refresh the progress line runs until the last part is here.
                        _ui.update { it.copy(status = HistoryStatus.READY) }
                        redraw()
                        // The first rows can be air rows that arrive after an empty list of readings.
                        if (wasEmpty && !rowsTouched) openNewest()
                        if (_ui.value.content?.table?.isNotEmpty() == true) showTarget()
                    }
                    is Loaded.SessionEnded -> app.sessionEnded()
                    is Loaded.Gone -> end(HistoryStatus.GONE)
                    is Loaded.Failed -> fail()
                }
            }
            if (!loaded) return@launch
            val listFailed = list != null && list.await() !is Loaded.Success
            otherJob?.join()
            ensureActive()
            _ui.update { it.copy(refreshing = false, refreshFailed = keep && (listFailed || partFailed || otherLost)) }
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
        val comparison = compared()
        _ui.update { it.copy(comparison = comparison) }
        val rows = rows ?: return
        _ui.update { ui ->
            val content = historyContent(input(rows))
            val charts = content.everySection.associate { it.id to it.chart }
            val page = ui.page.coerceAtMost(content.pages - 1)
            val stillMarked = ui.marked != null && content.pageOf(ui.marked) == page
            val wayBack = ui.wayBack?.takeIf { if (it.section == null) content.pageOf(it.date) == page else stillMarked }
            ui.copy(
                content = content,
                page = page,
                marked = if (stillMarked) ui.marked else null,
                wayBack = wayBack,
                chartDates = ui.chartDates.filter { (id, date) -> date == null || charts[id]?.dates?.contains(date) == true },
            ).withViewer()
        }
        redrawExplore()
    }

    /** The newest date on the page starts open. */
    private fun openNewest() = _ui.update { ui ->
        ui.copy(openDates = setOfNotNull(ui.content?.page(ui.page)?.firstOrNull()?.date))
    }

    private fun <T> Part<T>.orEarlier(earlier: Part<T>): Part<T> =
        if (earlier is Part.Ready && (this is Part.Loading || this is Part.Failed)) earlier else this

    /** A refresh keeps the parts it had until newer ones arrive, and when those fail. */
    private fun Weather.keeping(before: Weather?): Weather = if (before == null) this else Weather(
        air.orEarlier(before.air), sea.orEarlier(before.sea), precipitation.orEarlier(before.precipitation), sunshine.orEarlier(before.sunshine),
        (if (pictures.failed) Part.Failed else pictures).orEarlier(before.pictures).let { if (it is Part.Failed) pictures else it },
    )

    private val Part<Pictures>.failed get() = this is Part.Failed || this is Part.Ready && value.failed

    private fun <T> Part<T>.only(inRange: (T) -> T): Part<T> = if (this is Part.Ready) Part.Ready(inRange(value)) else this

    /** Without the rows outside [range]: after midnight in the city, a period has moved on. */
    private fun Weather.within(range: DateRange): Weather {
        val dates = range.from..range.to
        return Weather(
            air.only { kept -> kept.copy(rows = kept.rows.filter { it.date in dates }) },
            sea.only { kept -> kept.filter { it.date in dates } },
            precipitation.only { kept -> kept.filter { it.date in dates } },
            sunshine.only { kept -> kept.filter { it.date in dates } },
            pictures.only { kept -> kept.copy(rows = kept.rows.filter { it.date in dates }) },
        )
    }

    private val Weather.isLoading: Boolean get() = listOf(air, sea, precipitation, sunshine, pictures).any { it is Part.Loading }

    /** Whether a part that [before] had couldn't be read again. */
    private fun Weather.lost(before: Weather): Boolean = listOf(
        air to before.air, sea to before.sea, precipitation to before.precipitation, sunshine to before.sunshine,
    ).any { (new, old) -> new is Part.Failed && old is Part.Ready } || pictures.failed && before.pictures is Part.Ready

    companion object {
        /** The names of what is saved. History opens with the first five, when a route sets them. */
        const val PERIOD = "period"
        const val SOURCE = "source"
        const val FROM = "from"
        const val TO = "to"
        const val DATE = "date"
        private const val PAGE = "page"
        private const val COMPARE = "compare"
    }
}
